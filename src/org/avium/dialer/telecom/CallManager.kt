package org.avium.dialer.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.avium.dialer.R
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object CallManager {

    private data class ResolvedContact(
        val name: String?,
        val photoUri: String?,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idCounter = AtomicInteger(1)

    private var inCallService: AviumInCallService? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var canAddCallState: Boolean = true
    @Volatile
    private var usingModernEndpoints: Boolean = false
    private var dtmfStopJob: Job? = null

    private val callToId = ConcurrentHashMap<Call, String>()
    private val idToCall = ConcurrentHashMap<String, Call>()
    private val callbacks = ConcurrentHashMap<String, Call.Callback>()
    private val resolvedContacts = ConcurrentHashMap<String, ResolvedContact>()
    private val everRingingIds = ConcurrentHashMap.newKeySet<String>()
    private val activeStartMillis = ConcurrentHashMap<String, Long>()

    private val _uiState = MutableStateFlow(InCallUiState())
    val uiState: StateFlow<InCallUiState> = _uiState.asStateFlow()

    fun attachService(service: AviumInCallService) {
        inCallService = service
        canAddCallState = runCatching { service.canAddCall() }.getOrDefault(true)
        runCatching { service.currentCallEndpoint }.getOrNull()?.let { endpoint ->
            usingModernEndpoints = true
            _uiState.update { it.copy(currentEndpoint = endpoint.toUi(), canAddCall = canAddCallState) }
        } ?: run {
            @Suppress("DEPRECATION")
            runCatching { service.callAudioState }.getOrNull()?.let { audioState ->
                if (!usingModernEndpoints) {
                    onLegacyAudioStateChanged(audioState)
                }
            }
        }
        val existingCalls = runCatching { service.calls }.getOrDefault(emptyList())
        existingCalls.forEach { addCall(it) }
        publishState()
    }

    fun detachService(service: AviumInCallService) {
        if (inCallService === service) {
            dtmfStopJob?.cancel()
            dtmfStopJob = null
            releaseProximityWakeLock(clearReference = true)
            usingModernEndpoints = false
            inCallService = null
        }
    }

    fun onCanAddCallChanged(canAddCall: Boolean) {
        canAddCallState = canAddCall
        publishState()
    }

    fun addCall(call: Call) {
        if (callToId.containsKey(call)) {
            publishState()
            return
        }
        val id = "call_${idCounter.getAndIncrement()}"
        callToId[call] = id
        idToCall[id] = call

        val initialStatus = mapState(call.details?.state ?: Call.STATE_NEW)
        if (initialStatus == CallStatus.RINGING) {
            everRingingIds.add(id)
        } else if (initialStatus == CallStatus.ACTIVE) {
            activeStartMillis.putIfAbsent(id, System.currentTimeMillis())
        }

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                when (mapState(state)) {
                    CallStatus.RINGING -> everRingingIds.add(id)
                    CallStatus.ACTIVE -> activeStartMillis.putIfAbsent(id, System.currentTimeMillis())
                    else -> Unit
                }
                publishState()
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                lookupContactIfNeeded(id, call)
                publishState()
            }

            override fun onChildrenChanged(call: Call, children: List<Call>) {
                publishState()
            }

            override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) {
                publishState()
            }

            override fun onPostDialWait(call: Call, remainingPostDialSequence: String) {
                _uiState.update {
                    it.copy(postDialPrompt = PostDialPrompt(id, remainingPostDialSequence))
                }
            }
        }
        callbacks[id] = callback
        call.registerCallback(callback)

        lookupContactIfNeeded(id, call)
        publishState()
    }

    fun removeCall(call: Call) {
        val id = callToId.remove(call) ?: return
        idToCall.remove(id)
        callbacks.remove(id)?.let { cb ->
            runCatching { call.unregisterCallback(cb) }
        }

        val wasRinging = everRingingIds.remove(id)
        activeStartMillis.remove(id)
        val disconnectCode = call.details?.disconnectCause?.code
        val resolved = resolvedContacts.remove(id)

        val ctx = inCallService
        if (ctx != null && wasRinging && disconnectCode == DisconnectCause.MISSED) {
            val number = extractNumber(call)
            val displayName = resolved?.name
                ?: call.details?.contactDisplayName?.takeIf { it.isNotBlank() }
                ?: call.details?.callerDisplayName?.takeIf { it.isNotBlank() }
                ?: formatNumber(number)
            CallNotificationManager.postMissedCallNotification(ctx, displayName, number)
        }

        _uiState.update { cur ->
            var next = cur
            if (next.postDialPrompt?.callId == id) {
                next = next.copy(postDialPrompt = null)
            }
            if (idToCall.isEmpty()) {
                next = next.copy(dtmfTyped = "")
            }
            next
        }

        publishState()
    }

    fun onCallEndpointChanged(endpoint: CallEndpoint) {
        usingModernEndpoints = true
        val ui = endpoint.toUi()
        _uiState.update { it.copy(currentEndpoint = ui) }
        val latest = _uiState.value
        updateProximityWakeLock(latest)
        inCallService?.syncForegroundAndNotification(latest)
    }

    fun onAvailableEndpointsChanged(endpoints: List<CallEndpoint>) {
        usingModernEndpoints = true
        val mapped = endpoints.map { it.toUi() }
        _uiState.update { it.copy(availableEndpoints = mapped) }
    }

    fun onMuteStateChanged(isMuted: Boolean) {
        _uiState.update { it.copy(isMuted = isMuted) }
        inCallService?.syncForegroundAndNotification(_uiState.value)
    }

    @Suppress("DEPRECATION")
    fun onLegacyAudioStateChanged(audioState: CallAudioState) {
        if (usingModernEndpoints) return
        val current = AudioEndpointUi(
            id = "legacy_${audioState.route}",
            name = "",
            type = mapLegacyRoute(audioState.route),
            legacyRouteMask = audioState.route,
        )
        val mask = audioState.supportedRouteMask
        val list = buildList {
            if (mask and CallAudioState.ROUTE_EARPIECE != 0) {
                add(AudioEndpointUi("earpiece", "", AudioEndpointType.EARPIECE, legacyRouteMask = CallAudioState.ROUTE_EARPIECE))
            }
            if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) {
                add(AudioEndpointUi("wired", "", AudioEndpointType.WIRED_HEADSET, legacyRouteMask = CallAudioState.ROUTE_WIRED_HEADSET))
            }
            if (mask and CallAudioState.ROUTE_BLUETOOTH != 0) {
                add(AudioEndpointUi("bt", "", AudioEndpointType.BLUETOOTH, legacyRouteMask = CallAudioState.ROUTE_BLUETOOTH))
            }
            if (mask and CallAudioState.ROUTE_SPEAKER != 0) {
                add(AudioEndpointUi("speaker", "", AudioEndpointType.SPEAKER, legacyRouteMask = CallAudioState.ROUTE_SPEAKER))
            }
        }
        _uiState.update { cur ->
            cur.copy(
                isMuted = audioState.isMuted,
                currentEndpoint = current,
                availableEndpoints = if (cur.availableEndpoints.isEmpty()) list else cur.availableEndpoints,
            )
        }
        val latest = _uiState.value
        updateProximityWakeLock(latest)
        inCallService?.syncForegroundAndNotification(latest)
    }

    fun answer(callId: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        runCatching { call.answer(VideoProfile.STATE_AUDIO_ONLY) }
    }

    fun reject(callId: String? = null, smsMessage: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        runCatching {
            if (!smsMessage.isNullOrBlank()) {
                call.reject(true, smsMessage)
            } else {
                call.reject(false, null)
            }
        }
    }

    fun disconnect(callId: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        runCatching {
            if (mapState(call.details?.state ?: Call.STATE_NEW) == CallStatus.RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
        }
    }

    fun toggleHold(callId: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        runCatching {
            if (mapState(call.details?.state ?: Call.STATE_NEW) == CallStatus.HOLDING) {
                call.unhold()
            } else {
                call.hold()
            }
        }
    }

    fun swapCalls() {
        val primaryId = _uiState.value.primaryCall?.id
        val primary = primaryId?.let { idToCall[it] }
        val secondaryId = _uiState.value.secondaryCall?.id
        val secondary = secondaryId?.let { idToCall[it] }

        runCatching {
            when {
                secondary != null && mapState(secondary.details?.state ?: Call.STATE_NEW) == CallStatus.HOLDING -> {
                    secondary.unhold()
                }
                primary != null && ((primary.details?.callCapabilities ?: 0) and Call.Details.CAPABILITY_SWAP_CONFERENCE) != 0 -> {
                    primary.swapConference()
                }
                primary != null && secondary != null && mapState(primary.details?.state ?: Call.STATE_NEW) == CallStatus.ACTIVE -> {
                    primary.hold()
                }
            }
        }
    }

    fun mergeConference() {
        val primaryId = _uiState.value.primaryCall?.id ?: return
        val secondaryId = _uiState.value.secondaryCall?.id
        val primary = idToCall[primaryId] ?: return
        val secondary = secondaryId?.let { idToCall[it] }
        runCatching {
            val conferenceable = runCatching { primary.conferenceableCalls }.getOrDefault(emptyList())
            val target = if (secondary != null && conferenceable.contains(secondary)) {
                secondary
            } else {
                conferenceable.firstOrNull()
            }
            if (target != null) {
                primary.conference(target)
            } else if (((primary.details?.callCapabilities ?: 0) and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0) {
                primary.mergeConference()
            } else if (secondary != null) {
                primary.conference(secondary)
            }
        }
    }

    fun toggleMute() {
        val service = inCallService ?: return
        val nextMuted = !_uiState.value.isMuted
        runCatching { service.setMuted(nextMuted) }
    }

    fun selectAudioEndpoint(endpoint: AudioEndpointUi) {
        val service = inCallService ?: return
        val modern = endpoint.callEndpoint
        if (modern != null) {
            runCatching {
                service.requestCallEndpointChange(
                    modern,
                    service.mainExecutor,
                    object : OutcomeReceiver<Void, CallEndpointException> {
                        override fun onResult(result: Void?) {
                            // Updated via onCallEndpointChanged callback.
                        }

                        override fun onError(error: CallEndpointException) {
                            // Fallback ignored cleanly.
                        }
                    },
                )
            }
        } else if (endpoint.legacyRouteMask != 0) {
            @Suppress("DEPRECATION")
            runCatching { service.setAudioRoute(endpoint.legacyRouteMask) }
        }
    }

    fun toggleSpeaker() {
        val state = _uiState.value
        val targetType = if (state.isSpeakerOn) {
            val hasBt = state.availableEndpoints.any { it.type == AudioEndpointType.BLUETOOTH }
            val hasWired = state.availableEndpoints.any { it.type == AudioEndpointType.WIRED_HEADSET }
            when {
                hasBt -> AudioEndpointType.BLUETOOTH
                hasWired -> AudioEndpointType.WIRED_HEADSET
                else -> AudioEndpointType.EARPIECE
            }
        } else {
            AudioEndpointType.SPEAKER
        }
        val match = state.availableEndpoints.firstOrNull { it.type == targetType }
        if (match != null) {
            selectAudioEndpoint(match)
        } else {
            @Suppress("DEPRECATION")
            val fallbackRoute = if (targetType == AudioEndpointType.SPEAKER) {
                CallAudioState.ROUTE_SPEAKER
            } else {
                CallAudioState.ROUTE_EARPIECE
            }
            @Suppress("DEPRECATION")
            runCatching { inCallService?.setAudioRoute(fallbackRoute) }
        }
    }

    fun playDtmf(digit: Char) {
        val call = resolveTargetCall(null) ?: return
        dtmfStopJob?.cancel()
        runCatching {
            call.stopDtmfTone()
            call.playDtmfTone(digit)
            _uiState.update { it.copy(dtmfTyped = it.dtmfTyped + digit) }
        }
        dtmfStopJob = scope.launch(Dispatchers.Main) {
            delay(150L)
            runCatching { call.stopDtmfTone() }
        }
    }

    fun stopDtmf() {
        dtmfStopJob?.cancel()
        dtmfStopJob = null
        val call = resolveTargetCall(null) ?: return
        runCatching { call.stopDtmfTone() }
    }

    fun respondPostDial(proceed: Boolean) {
        val prompt = _uiState.value.postDialPrompt ?: return
        val call = idToCall[prompt.callId]
        _uiState.update { it.copy(postDialPrompt = null) }
        runCatching { call?.postDialContinue(proceed) }
    }

    private fun resolveTargetCall(callId: String?): Call? {
        if (callId != null) {
            idToCall[callId]?.let { return it }
        }
        val primaryId = _uiState.value.primaryCall?.id
        return primaryId?.let { idToCall[it] } ?: idToCall.values.firstOrNull()
    }

    private fun publishState() {
        val ctx = inCallService
        val allInfos = idToCall.entries.mapNotNull { (id, call) ->
            // Skip child calls that are already represented by a parent conference call.
            if (call.parent != null) return@mapNotNull null
            buildCallInfo(ctx, id, call)
        }.sortedBy { priorityOf(it.status) }

        val liveInfos = allInfos.filter { it.status != CallStatus.DISCONNECTED }
        val displayInfos = liveInfos.ifEmpty { allInfos }

        val primary = displayInfos.firstOrNull()
        val secondary = displayInfos.getOrNull(1)

        _uiState.update { cur ->
            cur.copy(
                primaryCall = primary,
                secondaryCall = secondary,
                allCalls = displayInfos,
                canAddCall = canAddCallState,
            )
        }
        val latest = _uiState.value
        updateProximityWakeLock(latest)
        ctx?.syncForegroundAndNotification(latest)
    }

    private fun buildCallInfo(context: Context?, id: String, call: Call): CallInfo {
        val details = call.details
        val status = mapState(details?.state ?: Call.STATE_NEW)
        val caps = details?.callCapabilities ?: 0
        val props = details?.callProperties ?: 0
        val isConference = (props and Call.Details.PROPERTY_CONFERENCE) != 0 ||
            call.children?.isNotEmpty() == true
        val number = extractNumber(call)
        val resolved = resolvedContacts[id]

        val rawName = when {
            isConference -> context?.getString(R.string.conference_call) ?: "Conference"
            !resolved?.name.isNullOrBlank() -> resolved!!.name!!
            !details?.contactDisplayName.isNullOrBlank() -> details!!.contactDisplayName!!
            !details?.callerDisplayName.isNullOrBlank() -> details!!.callerDisplayName!!
            number.isNotBlank() -> formatNumber(number)
            else -> context?.getString(R.string.unknown_caller) ?: "Unknown"
        }

        val simLabel = resolveSimLabel(context, details)
        val connectTime = details?.connectTimeMillis?.takeIf { it > 0L }
            ?: if (status == CallStatus.ACTIVE) activeStartMillis[id] ?: 0L else 0L
        val canMerge = (caps and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0 ||
            runCatching { call.conferenceableCalls.isNotEmpty() }.getOrDefault(false)

        return CallInfo(
            id = id,
            number = number,
            displayName = rawName,
            photoUri = resolved?.photoUri,
            status = status,
            connectTimeMillis = connectTime,
            isConference = isConference,
            isHdVoice = (props and Call.Details.PROPERTY_HIGH_DEF_AUDIO) != 0,
            isWifiCall = (props and Call.Details.PROPERTY_WIFI) != 0,
            canHold = (caps and Call.Details.CAPABILITY_HOLD) != 0 ||
                (caps and Call.Details.CAPABILITY_SUPPORT_HOLD) != 0,
            canMute = (caps and Call.Details.CAPABILITY_MUTE) != 0,
            canMerge = canMerge,
            canSwap = (caps and Call.Details.CAPABILITY_SWAP_CONFERENCE) != 0,
            canAddCall = canAddCallState,
            simLabel = simLabel,
        )
    }

    private fun resolveSimLabel(context: Context?, details: Call.Details?): String? {
        if (context == null || details?.accountHandle == null) return null
        return runCatching {
            val tm = context.getSystemService(TelecomManager::class.java) ?: return null
            tm.getPhoneAccount(details.accountHandle)?.label?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun lookupContactIfNeeded(id: String, call: Call) {
        val ctx = inCallService ?: return
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val number = extractNumber(call)
        if (number.isBlank()) return
        if (resolvedContacts.containsKey(id)) return

        scope.launch {
            val lookup = runCatching {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number),
                )
                ctx.contentResolver.query(
                    uri,
                    arrayOf(
                        ContactsContract.PhoneLookup.DISPLAY_NAME,
                        ContactsContract.PhoneLookup.PHOTO_URI,
                    ),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        ResolvedContact(
                            name = cursor.getString(0),
                            photoUri = cursor.getString(1),
                        )
                    } else {
                        null
                    }
                }
            }.getOrNull()

            if (lookup != null) {
                resolvedContacts[id] = lookup
                CallNotificationManager.decodeAndCacheCircularBitmap(ctx, lookup.photoUri)
                withContext(Dispatchers.Main) {
                    if (idToCall.containsKey(id)) {
                        publishState()
                    }
                }
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun updateProximityWakeLock(state: InCallUiState) {
        val ctx = inCallService ?: return
        val status = state.primaryCall?.status
        val shouldHoldProximity = state.currentEndpoint.type == AudioEndpointType.EARPIECE &&
            status in setOf(CallStatus.DIALING, CallStatus.CONNECTING, CallStatus.ACTIVE, CallStatus.HOLDING)

        if (shouldHoldProximity) {
            if (proximityWakeLock == null) {
                val pm = ctx.getSystemService(PowerManager::class.java)
                if (pm != null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                    proximityWakeLock = pm.newWakeLock(
                        PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                        "AviumDialer:InCallProximity",
                    )
                }
            }
            proximityWakeLock?.let { lock ->
                if (!lock.isHeld) {
                    runCatching { lock.acquire() }
                }
            }
        } else {
            releaseProximityWakeLock()
        }
    }

    private fun releaseProximityWakeLock(clearReference: Boolean = false) {
        proximityWakeLock?.let { lock ->
            if (lock.isHeld) {
                runCatching { lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) }
            }
        }
        if (clearReference) {
            proximityWakeLock = null
        }
    }

    private fun extractNumber(call: Call): String {
        return call.details?.handle?.schemeSpecificPart?.trim().orEmpty()
    }

    private fun formatNumber(number: String): String {
        if (number.isBlank()) return ""
        return runCatching {
            PhoneNumberUtils.formatNumber(number, Locale.getDefault().country) ?: number
        }.getOrDefault(number)
    }

    private fun mapState(state: Int): CallStatus = when (state) {
        Call.STATE_NEW, Call.STATE_SELECT_PHONE_ACCOUNT -> CallStatus.NEW
        Call.STATE_DIALING -> CallStatus.DIALING
        Call.STATE_CONNECTING -> CallStatus.CONNECTING
        Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> CallStatus.RINGING
        Call.STATE_ACTIVE -> CallStatus.ACTIVE
        Call.STATE_HOLDING -> CallStatus.HOLDING
        Call.STATE_DISCONNECTING -> CallStatus.DISCONNECTING
        Call.STATE_DISCONNECTED -> CallStatus.DISCONNECTED
        else -> CallStatus.ACTIVE
    }

    private fun priorityOf(status: CallStatus): Int = when (status) {
        CallStatus.RINGING -> 0
        CallStatus.ACTIVE -> 1
        CallStatus.DIALING -> 2
        CallStatus.CONNECTING -> 3
        CallStatus.HOLDING -> 4
        CallStatus.NEW -> 5
        CallStatus.DISCONNECTING -> 6
        CallStatus.DISCONNECTED -> 7
    }

    private fun CallEndpoint.toUi(): AudioEndpointUi {
        val mappedType = when (endpointType) {
            CallEndpoint.TYPE_EARPIECE -> AudioEndpointType.EARPIECE
            CallEndpoint.TYPE_SPEAKER -> AudioEndpointType.SPEAKER
            CallEndpoint.TYPE_WIRED_HEADSET -> AudioEndpointType.WIRED_HEADSET
            CallEndpoint.TYPE_BLUETOOTH -> AudioEndpointType.BLUETOOTH
            CallEndpoint.TYPE_STREAMING -> AudioEndpointType.STREAMING
            else -> AudioEndpointType.UNKNOWN
        }
        return AudioEndpointUi(
            id = identifier.toString(),
            name = endpointName.toString(),
            type = mappedType,
            callEndpoint = this,
        )
    }

    @Suppress("DEPRECATION")
    private fun mapLegacyRoute(route: Int): AudioEndpointType = when (route) {
        CallAudioState.ROUTE_SPEAKER -> AudioEndpointType.SPEAKER
        CallAudioState.ROUTE_BLUETOOTH -> AudioEndpointType.BLUETOOTH
        CallAudioState.ROUTE_WIRED_HEADSET -> AudioEndpointType.WIRED_HEADSET
        CallAudioState.ROUTE_EARPIECE -> AudioEndpointType.EARPIECE
        else -> AudioEndpointType.EARPIECE
    }
}
