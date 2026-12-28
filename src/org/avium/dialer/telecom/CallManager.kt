package org.avium.dialer.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.OutcomeReceiver
import android.os.PowerManager
import android.widget.Toast
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.Connection
import android.telecom.InCallService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.PhoneAccountSuggestion
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.view.Surface
import android.telephony.DisconnectCause as TelephonyDisconnectCause
import android.telephony.AccessNetworkConstants
import android.telephony.NetworkRegistrationInfo
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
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
import org.avium.dialer.data.CallerIdInfo
import org.avium.dialer.data.DialerPreferences
import org.avium.dialer.data.PhoneIntelligence
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object CallManager {

    private data class ResolvedContact(
        val name: String?,
        val photoUri: String?,
    )

    private const val MIN_VALID_EPOCH_MILLIS = 1_000_000_000_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val idCounter = AtomicInteger(1)

    private var inCallService: AviumInCallService? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null
    @Volatile
    private var canAddCallState: Boolean = true
    @Volatile
    private var usingModernEndpoints: Boolean = false
    private var dtmfStopJob: Job? = null
    private var clearDisconnectedJob: Job? = null
    private var statusBannerJob: Job? = null
    @Volatile
    private var crbtTipDisplayedInSession: Boolean = false

    private val callToId = ConcurrentHashMap<Call, String>()
    private val idToCall = ConcurrentHashMap<String, Call>()
    private val callbacks = ConcurrentHashMap<String, Call.Callback>()
    private val videoCallbacks = ConcurrentHashMap<String, InCallService.VideoCall.Callback>()
    private val callUsingFrontCamera = ConcurrentHashMap<String, Boolean>()
    private val boundCameraId = ConcurrentHashMap<String, String?>()
    private val peerVideoDims = ConcurrentHashMap<String, Pair<Int, Int>>()
    private val crbtDismissedCalls = ConcurrentHashMap.newKeySet<String>()
    private val autoRecordTriggeredCalls = ConcurrentHashMap.newKeySet<String>()
    private val activeStartMillis = ConcurrentHashMap<String, Long>()
    private val callAddedMillis = ConcurrentHashMap<String, Long>()
    private val userInitiatedDisconnectIds = ConcurrentHashMap.newKeySet<String>()
    private val resolvedContacts = ConcurrentHashMap<String, ResolvedContact>()
    private val resolvedCallerIds = ConcurrentHashMap<String, CallerIdInfo>()
    private val resolvedLocations = ConcurrentHashMap<String, String>()
    private val contactLookupJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    private var activeDisplaySurface: Surface? = null
    @Volatile
    private var activePreviewSurface: Surface? = null

    private val _uiState = MutableStateFlow(InCallUiState())
    val uiState: StateFlow<InCallUiState> = _uiState.asStateFlow()

    fun attachService(service: AviumInCallService) {
        inCallService = service
        canAddCallState = runCatching { service.canAddCall() }.getOrDefault(true)

        @Suppress("DEPRECATION")
        val legacyAudio = runCatching { service.callAudioState }.getOrNull()
        if (legacyAudio != null) {
            _uiState.update { it.copy(isMuted = legacyAudio.isMuted, canAddCall = canAddCallState) }
        }

        val modernEndpoint = runCatching { service.currentCallEndpoint }.getOrNull()
        if (modernEndpoint != null) {
            usingModernEndpoints = true
            _uiState.update { it.copy(currentEndpoint = modernEndpoint.toUi(), canAddCall = canAddCallState) }
        } else if (legacyAudio != null) {
            onLegacyAudioStateChanged(legacyAudio)
        }

        val existingCalls = runCatching { service.calls }.getOrDefault(emptyList())
        existingCalls.forEach { addCall(it) }
        publishState()
    }

    fun detachService(service: AviumInCallService) {
        if (inCallService === service) {
            dtmfStopJob?.cancel()
            dtmfStopJob = null
            clearDisconnectedJob?.cancel()
            clearDisconnectedJob = null
            statusBannerJob?.cancel()
            statusBannerJob = null
            contactLookupJobs.values.forEach { it.cancel() }
            contactLookupJobs.clear()

            for ((id, call) in idToCall) {
                callbacks[id]?.let { cb ->
                    runCatching { call.unregisterCallback(cb) }
                }
                unregisterVideoCallback(id, call)
            }
            activeDisplaySurface = null
            activePreviewSurface = null
            stopRecordingInternal(notifySaved = true, showToast = true)
            statusBannerJob?.cancel()
            statusBannerJob = null
            callToId.clear()
            idToCall.clear()
            callbacks.clear()
            videoCallbacks.clear()
            callUsingFrontCamera.clear()
            boundCameraId.clear()
            peerVideoDims.clear()
            crbtDismissedCalls.clear()
            autoRecordTriggeredCalls.clear()
            activeStartMillis.clear()
            callAddedMillis.clear()
            userInitiatedDisconnectIds.clear()
            resolvedContacts.clear()
            resolvedCallerIds.clear()
            resolvedLocations.clear()

            releaseProximityWakeLock(clearReference = true)
            usingModernEndpoints = false
            inCallService = null
            // Preserve any pending disconnect error dialog so InCallActivity does not vanish
            // immediately when Telecom unbinds right after an outgoing call fails.
            val preservedError = _uiState.value.pendingDisconnectError
            _uiState.value = InCallUiState(pendingDisconnectError = preservedError)
        }
    }

    fun dismissDisconnectError() {
        _uiState.update { it.copy(pendingDisconnectError = null) }
    }

    fun onCanAddCallChanged(canAddCall: Boolean) {
        canAddCallState = canAddCall
        publishState()
    }

    fun addCall(call: Call) {
        clearDisconnectedJob?.cancel()
        clearDisconnectedJob = null
        _uiState.update { it.copy(pendingDisconnectError = null) }

        if (callToId.containsKey(call)) {
            maybeHandlePhoneAccountSelection(callToId[call]!!, call)
            publishState()
            return
        }
        val id = "call_${idCounter.getAndIncrement()}"
        callToId[call] = id
        idToCall[id] = call
        callAddedMillis[id] = System.currentTimeMillis()

        val initialStatus = mapState(call.details?.state ?: Call.STATE_NEW)
        if (initialStatus == CallStatus.ACTIVE) {
            activeStartMillis.putIfAbsent(id, System.currentTimeMillis())
            maybeStartAutoRecording(id, call)
        }

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                val mapped = mapState(state)
                if (mapped == CallStatus.ACTIVE) {
                    activeStartMillis.putIfAbsent(id, System.currentTimeMillis())
                    maybeStartAutoRecording(id, call)
                }
                if (mapped == CallStatus.SELECT_PHONE_ACCOUNT) {
                    maybeHandlePhoneAccountSelection(id, call)
                } else {
                    clearPendingPhoneAccountFor(id)
                }
                if (mapped == CallStatus.DISCONNECTED && call.parent == null) {
                    stopRecordingInternal(notifySaved = true, showToast = true)
                    buildDisconnectError(inCallService, call.details?.disconnectCause, call, id)?.let { err ->
                        _uiState.update { it.copy(pendingDisconnectError = err) }
                    }
                }
                syncVideoCameraForCall(id, call)
                publishState()
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                lookupContactIfNeeded(id, call)
                registerVideoCallbackIfNeeded(id, call)
                syncVideoCameraForCall(id, call)
                if (mapState(details.state) == CallStatus.SELECT_PHONE_ACCOUNT) {
                    maybeHandlePhoneAccountSelection(id, call)
                }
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
        callUsingFrontCamera.putIfAbsent(id, true)
        registerVideoCallbackIfNeeded(id, call)
        syncVideoCameraForCall(id, call)

        lookupContactIfNeeded(id, call)
        if (initialStatus == CallStatus.SELECT_PHONE_ACCOUNT) {
            maybeHandlePhoneAccountSelection(id, call)
        }
        publishState()
    }

    fun removeCall(call: Call) {
        val id = callToId.remove(call) ?: return
        idToCall.remove(id)
        callbacks.remove(id)?.let { cb ->
            runCatching { call.unregisterCallback(cb) }
        }
        contactLookupJobs.remove(id)?.cancel()
        unregisterVideoCallback(id, call)
        callUsingFrontCamera.remove(id)
        peerVideoDims.remove(id)
        crbtDismissedCalls.remove(id)
        autoRecordTriggeredCalls.remove(id)
        if (idToCall.isEmpty()) {
            statusBannerJob?.cancel()
            statusBannerJob = null
            stopRecordingInternal(notifySaved = true, showToast = true)
        }

        val ctx = inCallService
        val cause = call.details?.disconnectCause
        val disconnectError = buildDisconnectError(ctx, cause, call, id)
        val finalSnapshot = buildCallInfo(ctx, id, call).copy(
            status = CallStatus.DISCONNECTED,
            disconnectCauseLabel = formatDisconnectCause(ctx, cause),
        )

        activeStartMillis.remove(id)
        callAddedMillis.remove(id)
        userInitiatedDisconnectIds.remove(id)
        resolvedContacts.remove(id)
        resolvedCallerIds.remove(id)
        resolvedLocations.remove(id)

        _uiState.update { cur ->
            var next = cur
            if (next.postDialPrompt?.callId == id) {
                next = next.copy(postDialPrompt = null)
            }
            if (next.pendingPhoneAccountSelection?.callId == id) {
                next = next.copy(pendingPhoneAccountSelection = null)
            }
            if (next.pendingVideoUpgradeRequest?.callId == id) {
                next = next.copy(pendingVideoUpgradeRequest = null)
            }
            if (idToCall.isEmpty()) {
                next = next.copy(dtmfTyped = "")
            }
            next
        }

        if (idToCall.isEmpty() && call.parent == null) {
            // Show disconnected state and surface any call-failure dialog until acknowledged.
            _uiState.update { cur ->
                cur.copy(
                    primaryCall = finalSnapshot,
                    secondaryCall = null,
                    allCalls = listOf(finalSnapshot),
                    pendingDisconnectError = disconnectError ?: cur.pendingDisconnectError,
                    canAddCall = canAddCallState,
                )
            }
            val latest = _uiState.value
            updateProximityWakeLock(latest)
            ctx?.syncForegroundAndNotification(latest)

            clearDisconnectedJob?.cancel()
            clearDisconnectedJob = scope.launch(Dispatchers.Main) {
                val holdMs = if (!finalSnapshot.disconnectCauseLabel.isNullOrBlank()) 1500L else 850L
                delay(holdMs)
                if (idToCall.isEmpty()) {
                    statusBannerJob?.cancel()
                    statusBannerJob = null
                    _uiState.update { cur ->
                        cur.copy(
                            primaryCall = null,
                            secondaryCall = null,
                            allCalls = emptyList(),
                            pendingPhoneAccountSelection = null,
                            postDialPrompt = null,
                            statusBannerMessage = null,
                            dtmfTyped = "",
                        )
                    }
                    val cleared = _uiState.value
                    updateProximityWakeLock(cleared)
                    inCallService?.syncForegroundAndNotification(cleared)
                }
            }
        } else {
            publishState()
        }
    }

    fun selectPhoneAccount(callId: String, handle: PhoneAccountHandle, setDefault: Boolean = false) {
        val call = idToCall[callId]
        clearPendingPhoneAccountFor(callId)
        if (call != null) {
            runCatching { call.phoneAccountSelected(handle, setDefault) }
        }
    }

    fun cancelPhoneAccountSelection(callId: String) {
        val call = idToCall[callId]
        userInitiatedDisconnectIds.add(callId)
        clearPendingPhoneAccountFor(callId)
        if (call != null) {
            runCatching { call.disconnect() }
        }
    }

    fun silenceRinger() {
        val ctx = inCallService ?: return
        runCatching {
            ctx.getSystemService(TelecomManager::class.java)?.silenceRinger()
        }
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
        val mapped = endpoints
            .map { it.toUi() }
            .distinctBy { it.id }
            .sortedWith(
                compareBy<AudioEndpointUi> { endpointSortOrder(it.type) }
                    .thenBy { it.name.lowercase(Locale.ROOT) },
            )
        _uiState.update { it.copy(availableEndpoints = mapped) }
    }

    fun onMuteStateChanged(isMuted: Boolean) {
        _uiState.update { it.copy(isMuted = isMuted) }
        inCallService?.syncForegroundAndNotification(_uiState.value)
    }

    @Suppress("DEPRECATION")
    fun onLegacyAudioStateChanged(audioState: CallAudioState) {
        if (usingModernEndpoints) {
            // Still keep mute state synchronized if Telecom sends it via legacy callback.
            if (_uiState.value.isMuted != audioState.isMuted) {
                _uiState.update { it.copy(isMuted = audioState.isMuted) }
                inCallService?.syncForegroundAndNotification(_uiState.value)
            }
            return
        }
        val activeBt = runCatching { audioState.activeBluetoothDevice }.getOrNull()
        val supportedBt = runCatching { audioState.supportedBluetoothDevices.orEmpty() }
            .getOrDefault(emptyList())
        val current = if (audioState.route == CallAudioState.ROUTE_BLUETOOTH && activeBt != null) {
            AudioEndpointUi(
                id = "bt_${activeBt.address}",
                name = extractBluetoothFriendlyName(activeBt),
                type = AudioEndpointType.BLUETOOTH,
                legacyRouteMask = CallAudioState.ROUTE_BLUETOOTH,
                bluetoothAddress = activeBt.address,
            )
        } else {
            AudioEndpointUi(
                id = "legacy_${audioState.route}",
                name = "",
                type = mapLegacyRoute(audioState.route),
                legacyRouteMask = audioState.route,
            )
        }
        val mask = audioState.supportedRouteMask
        val list = buildList {
            if (mask and CallAudioState.ROUTE_BLUETOOTH != 0) {
                if (supportedBt.isNotEmpty()) {
                    supportedBt.forEach { device ->
                        add(
                            AudioEndpointUi(
                                id = "bt_${device.address}",
                                name = extractBluetoothFriendlyName(device),
                                type = AudioEndpointType.BLUETOOTH,
                                legacyRouteMask = CallAudioState.ROUTE_BLUETOOTH,
                                bluetoothAddress = device.address,
                            ),
                        )
                    }
                } else {
                    add(AudioEndpointUi("bt", "", AudioEndpointType.BLUETOOTH, legacyRouteMask = CallAudioState.ROUTE_BLUETOOTH))
                }
            }
            if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) {
                add(AudioEndpointUi("wired", "", AudioEndpointType.WIRED_HEADSET, legacyRouteMask = CallAudioState.ROUTE_WIRED_HEADSET))
            }
            if (mask and CallAudioState.ROUTE_EARPIECE != 0) {
                add(AudioEndpointUi("earpiece", "", AudioEndpointType.EARPIECE, legacyRouteMask = CallAudioState.ROUTE_EARPIECE))
            }
            if (mask and CallAudioState.ROUTE_SPEAKER != 0) {
                add(AudioEndpointUi("speaker", "", AudioEndpointType.SPEAKER, legacyRouteMask = CallAudioState.ROUTE_SPEAKER))
            }
        }.sortedWith(
            compareBy<AudioEndpointUi> { endpointSortOrder(it.type) }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )
        _uiState.update { cur ->
            cur.copy(
                isMuted = audioState.isMuted,
                currentEndpoint = current,
                availableEndpoints = list,
            )
        }
        val latest = _uiState.value
        updateProximityWakeLock(latest)
        inCallService?.syncForegroundAndNotification(latest)
    }

    fun answer(callId: String? = null, videoState: Int = VideoProfile.STATE_AUDIO_ONLY) {
        val call = resolveTargetCall(callId) ?: return
        runCatching { call.answer(videoState) }
    }

    fun answerAsVideo(callId: String? = null) {
        val ctx = inCallService
        if (ctx != null && ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            showStatusBanner(ctx.getString(R.string.video_camera_permission_needed))
            answer(callId, VideoProfile.STATE_AUDIO_ONLY)
            return
        }
        answer(callId, VideoProfile.STATE_BIDIRECTIONAL)
    }

    fun requestVideoUpgrade(callId: String? = null) {
        val ctx = inCallService ?: return
        if (ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            showStatusBanner(ctx.getString(R.string.video_camera_permission_needed))
            return
        }
        val call = resolveTargetCall(callId) ?: return
        val vc = call.videoCall
        if (vc == null) {
            showStatusBanner(ctx.getString(R.string.video_call_unavailable))
            return
        }
        val cid = callToId[call] ?: return
        registerVideoCallbackIfNeeded(cid, call)
        runCatching {
            vc.sendSessionModifyRequest(VideoProfile(VideoProfile.STATE_BIDIRECTIONAL))
            showStatusBanner(ctx.getString(R.string.video_upgrade_requesting))
        }.onFailure {
            showStatusBanner(ctx.getString(R.string.video_call_unavailable))
        }
    }

    fun dismissVideoCrbt(callId: String? = null, disablePermanently: Boolean = false) {
        val ctx = inCallService
        val call = resolveTargetCall(callId)
        val cid = call?.let { callToId[it] } ?: _uiState.value.primaryCall?.id
        if (cid != null) {
            crbtDismissedCalls.add(cid)
        }
        if (ctx != null) {
            DialerPreferences.markVideoCrbtTipShown(ctx)
        }
        _uiState.update { it.copy(showFirstTimeCrbtTip = false) }
        if (disablePermanently && ctx != null) {
            DialerPreferences.setVideoCrbtEnabled(ctx, false)
            showStatusBanner(ctx.getString(R.string.crbt_disabled_forever_notice))
        } else if (ctx != null) {
            showStatusBanner(ctx.getString(R.string.crbt_hidden_notice))
        }
        // Immediately detach display surface so IMS video decoder stops rendering CRBT.
        activeDisplaySurface = null
        runCatching { call?.videoCall?.setDisplaySurface(null) }
        publishState()
    }

    fun isCallVideoCrbt(call: Call): Boolean {
        val details = call.details ?: return false
        val status = mapState(details.state)
        val isPreActiveState = status == CallStatus.DIALING ||
            status == CallStatus.CONNECTING ||
            status == CallStatus.RINGING
        if (!isPreActiveState) {
            return false
        }
        val videoState = details.videoState
        if (!VideoProfile.isVideo(videoState)) {
            return false
        }
        val extras = details.extras
        if (extras != null) {
            // AOSP 17 standard Video CRBT flag + common CN QTI/MTK vendor IMS extras
            if (extras.getBoolean("android.telephony.ims.extra.IS_USING_VIDEO_RINGBACK", false) ||
                extras.getBoolean("android.telecom.extra.IS_USING_VIDEO_RINGBACK", false) ||
                extras.getBoolean("org.codeaurora.extra.VIDEO_CRBT", false) ||
                extras.getInt("org.codeaurora.extra.VIDEO_CRBT", 0) != 0 ||
                extras.getBoolean("qti.ims.extra.VIDEO_CRBT", false) ||
                extras.getBoolean("com.mediatek.telecom.extra.IS_VIDEO_CRBT", false)
            ) {
                return true
            }
        }
        // Universal CN carrier Video CRBT (China Mobile / Telecom / Unicom):
        // Receive-only early-media video during outgoing ringing OR incoming ringing (caller video show).
        if (VideoProfile.isReceptionEnabled(videoState) && !VideoProfile.isTransmissionEnabled(videoState)) {
            return true
        }
        // For outgoing calls only: if the user initiated an audio-only call, any video injected before ACTIVE is CRBT.
        if (status == CallStatus.DIALING || status == CallStatus.CONNECTING) {
            val requestedState = details.intentExtras?.getInt(
                TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                VideoProfile.STATE_AUDIO_ONLY,
            ) ?: VideoProfile.STATE_AUDIO_ONLY
            return requestedState == VideoProfile.STATE_AUDIO_ONLY
        }
        return false
    }

    fun dismissFirstTimeCrbtTip(keepEnabled: Boolean = true) {
        val ctx = inCallService
        if (ctx != null) {
            DialerPreferences.markVideoCrbtTipShown(ctx)
        }
        _uiState.update { it.copy(showFirstTimeCrbtTip = false) }
        if (!keepEnabled) {
            dismissVideoCrbt(disablePermanently = true)
        }
    }

    fun downgradeToAudio(callId: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        val cid = callToId[call]
        runCatching {
            call.videoCall?.setCamera(null)
            if (cid != null) boundCameraId.remove(cid)
            call.videoCall?.sendSessionModifyRequest(VideoProfile(VideoProfile.STATE_AUDIO_ONLY))
        }
    }

    fun toggleCameraPause(callId: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        val vc = call.videoCall ?: return
        val curState = call.details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY
        val nextState = if (VideoProfile.isTransmissionEnabled(curState) && !VideoProfile.isPaused(curState)) {
            VideoProfile.STATE_RX_ENABLED
        } else {
            VideoProfile.STATE_BIDIRECTIONAL
        }
        runCatching {
            vc.sendSessionModifyRequest(VideoProfile(nextState))
        }
    }

    fun switchVideoCamera(callId: String? = null) {
        val call = resolveTargetCall(callId) ?: return
        val cid = callToId[call] ?: return
        val nextFront = !(callUsingFrontCamera[cid] ?: true)
        callUsingFrontCamera[cid] = nextFront
        boundCameraId.remove(cid)
        syncVideoCameraForCall(cid, call)
        publishState()
    }

    fun respondVideoUpgrade(callId: String, accept: Boolean) {
        val pending = _uiState.value.pendingVideoUpgradeRequest
        _uiState.update { it.copy(pendingVideoUpgradeRequest = null) }
        val call = idToCall[callId] ?: return
        val vc = call.videoCall ?: return
        val ctx = inCallService
        val grantVideo = accept &&
            (ctx == null || ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        val responseState = if (grantVideo) {
            pending?.requestedVideoState ?: VideoProfile.STATE_BIDIRECTIONAL
        } else {
            VideoProfile.STATE_AUDIO_ONLY
        }
        if (accept && !grantVideo && ctx != null) {
            showStatusBanner(ctx.getString(R.string.video_camera_permission_needed))
        }
        runCatching {
            vc.sendSessionModifyResponse(VideoProfile(responseState))
        }
        if (grantVideo) {
            syncVideoCameraForCall(callId, call)
        }
    }

    fun attachDisplaySurface(callId: String?, surface: Surface?) {
        val call = resolveTargetCall(callId)
        val ctx = inCallService
        val cid = call?.let { callToId[it] } ?: callId
        if (surface != null && call != null && isCallVideoCrbt(call)) {
            val allowed = (ctx == null || DialerPreferences.isVideoCrbtEnabled(ctx)) &&
                (cid == null || !crbtDismissedCalls.contains(cid))
            if (!allowed) {
                activeDisplaySurface = null
                runCatching { call.videoCall?.setDisplaySurface(null) }
                return
            }
        }
        activeDisplaySurface = surface
        if (call != null) {
            runCatching { call.videoCall?.setDisplaySurface(surface) }
        }
    }

    fun attachPreviewSurface(callId: String?, surface: Surface?) {
        activePreviewSurface = surface
        val call = resolveTargetCall(callId) ?: return
        val cid = callToId[call]
        runCatching { call.videoCall?.setPreviewSurface(surface) }
        if (surface != null && cid != null) {
            syncVideoCameraForCall(cid, call)
        }
    }

    fun setDeviceOrientation(callId: String?, degrees: Int) {
        val call = resolveTargetCall(callId) ?: return
        runCatching { call.videoCall?.setDeviceOrientation(degrees) }
    }

    fun toggleRecording(callId: String? = null) {
        if (CallRecorderManager.isRecording) {
            stopRecordingInternal(notifySaved = true, showToast = false)
            return
        }
        startRecordingInternal(callId, isAuto = false)
    }

    private fun maybeStartAutoRecording(id: String, call: Call) {
        val ctx = inCallService ?: return
        if (call.parent != null) return
        if (!DialerPreferences.isAutoRecordEnabled(ctx)) return
        if (!autoRecordTriggeredCalls.add(id)) return
        if (CallRecorderManager.isRecording) return
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        startRecordingInternal(id, isAuto = true)
    }

    private fun startRecordingInternal(callId: String? = null, isAuto: Boolean = false) {
        val ctx = inCallService ?: return
        val call = resolveTargetCall(callId)
        val peerLabel = call?.let { c ->
            val cid = callToId[c]
            resolvedContacts[cid]?.name?.takeIf { it.isNotBlank() }
                ?: c.details?.contactDisplayName?.takeIf { it.isNotBlank() }
                ?: extractNumber(c).takeIf { it.isNotBlank() }
        } ?: "Call"
        val res = CallRecorderManager.startRecording(ctx, peerLabel)
        if (res.isSuccess) {
            _uiState.update {
                it.copy(
                    isRecording = true,
                    recordingStartMillis = CallRecorderManager.recordingStartMillis,
                )
            }
            if (CallRecorderManager.usedMicFallback) {
                showStatusBanner(ctx.getString(R.string.incall_recording_mic_fallback))
                showMainToast(ctx, R.string.incall_recording_mic_fallback, Toast.LENGTH_LONG)
            } else {
                showStatusBanner(ctx.getString(R.string.incall_recording_started))
            }
        } else {
            _uiState.update { it.copy(isRecording = false, recordingStartMillis = 0L) }
            if (!isAuto) {
                showStatusBanner(ctx.getString(R.string.incall_recording_failed))
            }
        }
    }

    private fun stopRecordingInternal(notifySaved: Boolean, showToast: Boolean = false) {
        val ctx = inCallService
        val saved = CallRecorderManager.stopRecording(ctx)
        _uiState.update { it.copy(isRecording = false, recordingStartMillis = 0L) }
        if (notifySaved && saved != null && ctx != null) {
            showStatusBanner(ctx.getString(R.string.incall_recording_saved))
            if (showToast) {
                showMainToast(ctx, R.string.incall_recording_saved, Toast.LENGTH_SHORT)
            }
        }
    }

    private fun showMainToast(context: Context, messageRes: Int, duration: Int) {
        val appCtx = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            runCatching { Toast.makeText(appCtx, messageRes, duration).show() }
        }
    }

    private fun showStatusBanner(message: String) {
        statusBannerJob?.cancel()
        _uiState.update { it.copy(statusBannerMessage = message) }
        statusBannerJob = scope.launch(Dispatchers.Main) {
            delay(2800L)
            _uiState.update { cur ->
                if (cur.statusBannerMessage == message) cur.copy(statusBannerMessage = null) else cur
            }
        }
    }

    private fun registerVideoCallbackIfNeeded(id: String, call: Call) {
        if (videoCallbacks.containsKey(id)) return
        val vc = call.videoCall ?: return
        val cb = object : InCallService.VideoCall.Callback() {
            override fun onSessionModifyRequestReceived(videoProfile: VideoProfile) {
                val requested = videoProfile.videoState
                val current = call.details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY
                if (VideoProfile.isVideo(requested) && !VideoProfile.isVideo(current)) {
                    _uiState.update {
                        it.copy(pendingVideoUpgradeRequest = PendingVideoUpgradeRequest(id, requested))
                    }
                    inCallService?.launchInCallUi(showDialpad = false)
                } else {
                    // Auto-accept downgrade or pause/resume state change
                    runCatching { vc.sendSessionModifyResponse(videoProfile) }
                    syncVideoCameraForCall(id, call)
                    publishState()
                }
            }

            override fun onSessionModifyResponseReceived(
                status: Int,
                requestedProfile: VideoProfile?,
                responseProfile: VideoProfile?,
            ) {
                val ctx = inCallService
                if (status != Connection.VideoProvider.SESSION_MODIFY_REQUEST_SUCCESS && ctx != null) {
                    showStatusBanner(ctx.getString(R.string.video_upgrade_declined))
                }
                syncVideoCameraForCall(id, call)
                publishState()
            }

            override fun onCallSessionEvent(event: Int) {
                publishState()
            }

            override fun onPeerDimensionsChanged(width: Int, height: Int) {
                if (width > 0 && height > 0) {
                    peerVideoDims[id] = width to height
                    publishState()
                }
            }

            override fun onVideoQualityChanged(videoQuality: Int) {
                publishState()
            }

            override fun onCallDataUsageChanged(dataUsage: Long) = Unit

            override fun onCameraCapabilitiesChanged(cameraCapabilities: VideoProfile.CameraCapabilities?) {
                publishState()
            }
        }
        videoCallbacks[id] = cb
        runCatching { vc.registerCallback(cb) }
    }

    private fun unregisterVideoCallback(id: String, call: Call) {
        val cb = videoCallbacks.remove(id)
        val vc = call.videoCall
        if (vc != null) {
            runCatching { vc.setCamera(null) }
            runCatching { vc.setPreviewSurface(null) }
            runCatching { vc.setDisplaySurface(null) }
            if (cb != null) {
                runCatching { vc.unregisterCallback(cb) }
            }
        }
        boundCameraId.remove(id)
    }

    private fun syncVideoCameraForCall(id: String, call: Call) {
        val ctx = inCallService ?: return
        val vc = call.videoCall ?: return
        val details = call.details ?: return
        val status = mapState(details.state)
        val videoState = details.videoState
        val isCrbt = isCallVideoCrbt(call)
        val crbtAllowed = DialerPreferences.isVideoCrbtEnabled(ctx) && !crbtDismissedCalls.contains(id)
        if (isCrbt && !crbtAllowed) {
            runCatching { vc.setDisplaySurface(null) }
        }
        val shouldTransmit = !isCrbt &&
            status != CallStatus.DISCONNECTED &&
            status != CallStatus.DISCONNECTING &&
            VideoProfile.isTransmissionEnabled(videoState) &&
            !VideoProfile.isPaused(videoState)

        if (!shouldTransmit) {
            if (boundCameraId.remove(id) != null) {
                runCatching { vc.setCamera(null) }
            }
            return
        }

        if (ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val wantFront = callUsingFrontCamera[id] ?: true
        val camId = resolveCameraId(ctx, wantFront) ?: return
        if (boundCameraId[id] != camId) {
            runCatching {
                vc.setCamera(camId)
                boundCameraId[id] = camId
                activePreviewSurface?.let { surface ->
                    if (surface.isValid) vc.setPreviewSurface(surface) else activePreviewSurface = null
                }
                activeDisplaySurface?.let { surface ->
                    if (surface.isValid) vc.setDisplaySurface(surface) else activeDisplaySurface = null
                }
            }
        }
    }

    private fun resolveCameraId(context: Context, preferFront: Boolean): String? = runCatching {
        val cm = context.getSystemService(CameraManager::class.java) ?: return null
        val targetFacing = if (preferFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val ids = cm.cameraIdList
        ids.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
        } ?: ids.firstOrNull()
    }.getOrNull()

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
        callToId[call]?.let { userInitiatedDisconnectIds.add(it) }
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

    fun separateConferenceChild(childCallId: String) {
        val child = idToCall[childCallId] ?: return
        runCatching { child.splitFromConference() }
    }

    fun disconnectConferenceChild(childCallId: String) {
        val child = idToCall[childCallId] ?: return
        runCatching { child.disconnect() }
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
                            fallbackLegacyRoute(service, endpoint.type)
                        }
                    },
                )
            }.onFailure {
                fallbackLegacyRoute(service, endpoint.type)
            }
        } else if (endpoint.type == AudioEndpointType.BLUETOOTH && !endpoint.bluetoothAddress.isNullOrBlank()) {
            @Suppress("DEPRECATION")
            val targetDevice = runCatching {
                service.callAudioState?.supportedBluetoothDevices
                    ?.firstOrNull { it.address == endpoint.bluetoothAddress }
            }.getOrNull()
            @Suppress("DEPRECATION")
            if (targetDevice != null) {
                runCatching { service.requestBluetoothAudio(targetDevice) }
                    .onFailure { fallbackLegacyRoute(service, AudioEndpointType.BLUETOOTH) }
            } else {
                fallbackLegacyRoute(service, AudioEndpointType.BLUETOOTH)
            }
        } else if (endpoint.legacyRouteMask != 0) {
            @Suppress("DEPRECATION")
            runCatching { service.setAudioRoute(endpoint.legacyRouteMask) }
        } else {
            fallbackLegacyRoute(service, endpoint.type)
        }
    }

    @Suppress("DEPRECATION")
    private fun fallbackLegacyRoute(service: AviumInCallService, type: AudioEndpointType) {
        val route = when (type) {
            AudioEndpointType.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            AudioEndpointType.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
            AudioEndpointType.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
            else -> CallAudioState.ROUTE_EARPIECE
        }
        runCatching { service.setAudioRoute(route) }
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
            inCallService?.let { fallbackLegacyRoute(it, targetType) }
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
            delay(160L)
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

    private fun maybeHandlePhoneAccountSelection(callId: String, call: Call) {
        val ctx = inCallService ?: return
        val details = call.details
        val handles = extractAvailablePhoneAccounts(ctx, details)
        if (handles.isEmpty()) {
            return
        }
        if (handles.size == 1) {
            runCatching { call.phoneAccountSelected(handles.first(), false) }
            clearPendingPhoneAccountFor(callId)
            return
        }
        val options = resolveSimOptions(ctx, handles)
        val number = extractNumber(call)
        _uiState.update {
            it.copy(
                pendingPhoneAccountSelection = PendingPhoneAccountSelection(
                    callId = callId,
                    number = formatNumber(number).ifBlank { number },
                    options = options,
                ),
            )
        }
        ctx.launchInCallUi(showDialpad = false)
    }

    private fun clearPendingPhoneAccountFor(callId: String) {
        _uiState.update { cur ->
            if (cur.pendingPhoneAccountSelection?.callId == callId) {
                cur.copy(pendingPhoneAccountSelection = null)
            } else {
                cur
            }
        }
    }

    private fun extractAvailablePhoneAccounts(
        context: Context,
        details: Call.Details?,
    ): List<PhoneAccountHandle> {
        val bundles = listOfNotNull(details?.intentExtras, details?.extras)
        for (bundle in bundles) {
            val suggestions = runCatching {
                bundle.getParcelableArrayList(
                    Call.EXTRA_SUGGESTED_PHONE_ACCOUNTS,
                    PhoneAccountSuggestion::class.java,
                )
            }.getOrNull()
            if (!suggestions.isNullOrEmpty()) {
                return suggestions.map { it.phoneAccountHandle }
            }
            @Suppress("DEPRECATION")
            val legacyHandles = runCatching {
                bundle.getParcelableArrayList(
                    Call.AVAILABLE_PHONE_ACCOUNTS,
                    PhoneAccountHandle::class.java,
                )
            }.getOrNull()
            if (!legacyHandles.isNullOrEmpty()) {
                return legacyHandles
            }
        }
        return runCatching {
            context.getSystemService(TelecomManager::class.java)?.callCapablePhoneAccounts.orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun resolveSimOptions(
        context: Context,
        handles: List<PhoneAccountHandle>,
    ): List<InCallSimOption> {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val subMgr = context.getSystemService(SubscriptionManager::class.java)
        val subs = runCatching { subMgr?.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())

        return handles.mapIndexed { idx, handle ->
            val account = runCatching { telecom?.getPhoneAccount(handle) }.getOrNull()
            val matchingSub = subs.firstOrNull { sub ->
                handle.id == sub.subscriptionId.toString() ||
                    (!sub.iccId.isNullOrBlank() && handle.id.contains(sub.iccId))
            } ?: subs.getOrNull(idx)

            val label = matchingSub?.displayName?.toString()?.takeIf { it.isNotBlank() }
                ?: account?.label?.toString()?.takeIf { it.isNotBlank() }
                ?: "SIM ${idx + 1}"
            val slot = (matchingSub?.simSlotIndex ?: idx) + 1
            val accent = (matchingSub?.iconTint?.takeIf { it != 0 })
                ?: (account?.highlightColor?.takeIf { it != 0 })

            InCallSimOption(
                handle = handle,
                label = label,
                slotIndex = slot,
                accentColor = accent,
            )
        }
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

        val showCrbtTip = if (primary != null && primary.isShowingVideoCrbt && ctx != null) {
            val shouldShow = !DialerPreferences.hasShownVideoCrbtTip(ctx)
            if (shouldShow) {
                crbtTipDisplayedInSession = true
            }
            shouldShow
        } else {
            if (crbtTipDisplayedInSession && ctx != null) {
                // First CRBT encounter ended (answered or hung up): mark shown so we don't nag again.
                DialerPreferences.markVideoCrbtTipShown(ctx)
                crbtTipDisplayedInSession = false
            }
            false
        }
        _uiState.update { cur ->
            cur.copy(
                primaryCall = primary,
                secondaryCall = secondary,
                allCalls = displayInfos,
                showFirstTimeCrbtTip = showCrbtTip,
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

        val simMeta = resolveSimMeta(context, details)
        val connectTime = details?.connectTimeMillis?.takeIf { it > MIN_VALID_EPOCH_MILLIS }
            ?: if (status == CallStatus.ACTIVE) activeStartMillis[id] ?: 0L else 0L
        val canMerge = (caps and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0 ||
            runCatching { call.conferenceableCalls.isNotEmpty() }.getOrDefault(false)
        val disconnectLabel = if (status == CallStatus.DISCONNECTED) {
            formatDisconnectCause(context, details?.disconnectCause)
        } else {
            null
        }

        val participants = if (isConference) {
            runCatching { call.children.orEmpty() }.getOrDefault(emptyList()).mapNotNull { child ->
                val childId = callToId[child] ?: return@mapNotNull null
                val childDetails = child.details
                val childCaps = childDetails?.callCapabilities ?: 0
                val childNumber = extractNumber(child)
                val childResolved = resolvedContacts[childId]
                val childDisplay = when {
                    !childResolved?.name.isNullOrBlank() -> childResolved!!.name!!
                    !childDetails?.contactDisplayName.isNullOrBlank() -> childDetails!!.contactDisplayName!!
                    !childDetails?.callerDisplayName.isNullOrBlank() -> childDetails!!.callerDisplayName!!
                    childNumber.isNotBlank() -> formatNumber(childNumber)
                    else -> context?.getString(R.string.unknown_caller) ?: "Unknown"
                }
                ConferenceParticipant(
                    id = childId,
                    displayName = childDisplay,
                    number = if (childNumber.isNotBlank()) formatNumber(childNumber) else "",
                    photoUri = childResolved?.photoUri,
                    canSeparate = (childCaps and Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE) != 0,
                    canDisconnect = (childCaps and Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE) != 0 ||
                        childDetails?.state != Call.STATE_DISCONNECTED,
                )
            }
        } else {
            emptyList()
        }

        return CallInfo(
            id = id,
            number = number,
            displayName = rawName,
            photoUri = resolved?.photoUri,
            status = status,
            connectTimeMillis = connectTime,
            disconnectCauseLabel = disconnectLabel,
            isConference = isConference,
            conferenceParticipants = participants,
            isHdVoice = (props and Call.Details.PROPERTY_HIGH_DEF_AUDIO) != 0,
            isWifiCall = (props and Call.Details.PROPERTY_WIFI) != 0,
            videoState = details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY,
            isVideoCrbt = isCallVideoCrbt(call),
            isVideoCrbtAllowed = (context == null || DialerPreferences.isVideoCrbtEnabled(context)) &&
                !crbtDismissedCalls.contains(id),
            canUpgradeToVideo = call.videoCall != null && (
                (caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL) != 0 ||
                    ((caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_TX) != 0 &&
                        (caps and Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_RX) != 0)
            ),
            isUsingFrontCamera = callUsingFrontCamera[id] ?: true,
            peerVideoWidth = peerVideoDims[id]?.first ?: 0,
            peerVideoHeight = peerVideoDims[id]?.second ?: 0,
            canHold = (caps and Call.Details.CAPABILITY_HOLD) != 0,
            canMute = (caps and Call.Details.CAPABILITY_MUTE) != 0 ||
                status in setOf(CallStatus.DIALING, CallStatus.CONNECTING),
            canMerge = canMerge,
            canSwap = (caps and Call.Details.CAPABILITY_SWAP_CONFERENCE) != 0,
            canAddCall = canAddCallState,
            simLabel = simMeta.first,
            simSlotIndex = simMeta.second,
            simAccentColor = simMeta.third,
            geocodedLocation = resolvedLocations[id],
            callerIdLabel = resolvedCallerIds[id]?.label,
            callerIdIsRisk = resolvedCallerIds[id]?.isSpamOrRisk == true,
            callerIdIsVerified = resolvedCallerIds[id]?.isVerified == true,
        )
    }

    private fun formatDisconnectCause(context: Context?, cause: DisconnectCause?): String? {
        if (cause == null) return null
        cause.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (context == null) return null
        val telCode = cause.telephonyDisconnectCause
        when (telCode) {
            TelephonyDisconnectCause.POWER_OFF ->
                return context.getString(R.string.incall_disconnect_airplane_short)
            TelephonyDisconnectCause.OUT_OF_SERVICE,
            TelephonyDisconnectCause.SERVER_UNREACHABLE,
            TelephonyDisconnectCause.OUT_OF_NETWORK,
            -> return context.getString(R.string.incall_disconnect_no_network_short)
            TelephonyDisconnectCause.IMS_ACCESS_BLOCKED,
            TelephonyDisconnectCause.WIFI_LOST,
            -> return context.getString(R.string.incall_disconnect_ims_short)
            TelephonyDisconnectCause.ICC_ERROR ->
                return context.getString(R.string.incall_disconnect_no_sim_short)
            TelephonyDisconnectCause.EMERGENCY_ONLY ->
                return context.getString(R.string.incall_disconnect_emergency_only_short)
            TelephonyDisconnectCause.INVALID_NUMBER,
            TelephonyDisconnectCause.UNOBTAINABLE_NUMBER,
            -> return context.getString(R.string.incall_disconnect_invalid_number_short)
            TelephonyDisconnectCause.CALL_BARRED,
            TelephonyDisconnectCause.FDN_BLOCKED,
            TelephonyDisconnectCause.CS_RESTRICTED,
            TelephonyDisconnectCause.CS_RESTRICTED_NORMAL,
            TelephonyDisconnectCause.CS_RESTRICTED_EMERGENCY,
            -> return context.getString(R.string.incall_disconnect_restricted)
        }
        return when (cause.code) {
            DisconnectCause.BUSY -> context.getString(R.string.incall_disconnect_busy)
            DisconnectCause.REJECTED -> context.getString(R.string.incall_disconnect_rejected)
            DisconnectCause.MISSED -> context.getString(R.string.incall_disconnect_missed)
            DisconnectCause.ERROR -> context.getString(R.string.incall_disconnect_error)
            DisconnectCause.RESTRICTED -> context.getString(R.string.incall_disconnect_restricted)
            else -> cause.description?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun buildDisconnectError(
        context: Context?,
        cause: DisconnectCause?,
        call: Call? = null,
        callId: String? = null,
    ): CallDisconnectError? {
        if (context == null) return null
        val code = cause?.code ?: DisconnectCause.UNKNOWN
        val isOutgoing = call?.details?.callDirection == Call.Details.DIRECTION_OUTGOING
        val neverConnected = (call?.details?.connectTimeMillis ?: 0L) <= MIN_VALID_EPOCH_MILLIS &&
            (callId == null || !activeStartMillis.containsKey(callId))
        val addedAt = callId?.let { callAddedMillis[it] } ?: 0L
        val elapsedMs = if (addedAt > 0L) System.currentTimeMillis() - addedAt else Long.MAX_VALUE
        val isUserInitiated = callId != null && userInitiatedDisconnectIds.contains(callId)
        val isInstantOutgoingFailure = isOutgoing &&
            neverConnected &&
            elapsedMs in 0L..5000L &&
            !isUserInitiated &&
            code != DisconnectCause.BUSY &&
            code != DisconnectCause.REJECTED &&
            code != DisconnectCause.ANSWERED_ELSEWHERE &&
            code != DisconnectCause.CALL_PULLED

        // Normal call termination or user cancellation should not pop up a blocking error modal,
        // EXCEPT when an outgoing call instantly drops (<5s) without ever connecting and not hung up by user.
        if (!isInstantOutgoingFailure && (
            cause == null ||
            code == DisconnectCause.LOCAL ||
            code == DisconnectCause.REMOTE ||
            code == DisconnectCause.CANCELED ||
            code == DisconnectCause.MISSED ||
            code == DisconnectCause.ANSWERED_ELSEWHERE ||
            code == DisconnectCause.CALL_PULLED ||
            code == DisconnectCause.BUSY ||
            code == DisconnectCause.REJECTED
        )) {
            return null
        }

        val telCode = cause?.telephonyDisconnectCause ?: TelephonyDisconnectCause.NOT_DISCONNECTED
        val descText = cause?.description?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val labelText = cause?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val reasonUpper = cause?.reason?.uppercase(Locale.US).orEmpty()

        val isErrorCode = isInstantOutgoingFailure ||
            code == DisconnectCause.ERROR ||
            code == DisconnectCause.RESTRICTED ||
            (code == DisconnectCause.OTHER && (descText != null || telCode != TelephonyDisconnectCause.NOT_DISCONNECTED)) ||
            (code == DisconnectCause.UNKNOWN && descText != null)
        if (!isErrorCode) return null

        val airplaneOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)

        val tm = context.getSystemService(TelephonyManager::class.java)
        val callSubId = call?.details?.accountHandle?.let { handle ->
            runCatching { tm?.getSubscriptionId(handle) }.getOrNull()
        }?.takeIf { SubscriptionManager.isValidSubscriptionId(it) }
        val subTm = if (tm != null && callSubId != null) {
            runCatching { tm.createForSubscriptionId(callSubId) }.getOrDefault(tm)
        } else {
            tm
        }
        val serviceState = runCatching { subTm?.serviceState }.getOrNull()
        val voiceState = serviceState?.state ?: ServiceState.STATE_IN_SERVICE
        val hasActiveSim = runCatching {
            val sm = context.getSystemService(SubscriptionManager::class.java)
            (sm?.activeSubscriptionInfoCount ?: 0) > 0 ||
                tm?.simState == TelephonyManager.SIM_STATE_READY
        }.getOrDefault(true)

        val title = context.getString(R.string.incall_error_dialog_title)

        // 1. Airplane mode / radio off
        if (airplaneOn || telCode == TelephonyDisconnectCause.POWER_OFF ||
            voiceState == ServiceState.STATE_POWER_OFF || reasonUpper.contains("POWER_OFF")
        ) {
            return CallDisconnectError(
                title = title,
                message = context.getString(R.string.incall_error_airplane_mode),
                showNetworkSettings = true,
            )
        }

        // 2. Missing or unread SIM
        if (!hasActiveSim || telCode == TelephonyDisconnectCause.ICC_ERROR || reasonUpper.contains("ICC_ERROR")) {
            return CallDisconnectError(
                title = title,
                message = context.getString(R.string.incall_error_no_sim),
                showNetworkSettings = true,
            )
        }

        // 3. Emergency calls only
        if (telCode == TelephonyDisconnectCause.EMERGENCY_ONLY || voiceState == ServiceState.STATE_EMERGENCY_ONLY) {
            return CallDisconnectError(
                title = title,
                message = context.getString(R.string.incall_error_emergency_only),
                showNetworkSettings = true,
            )
        }

        // 4. IMS / VoLTE / Wi-Fi calling failure (also check live CS+PS / isImsRegistered state)
        val csRegistered = runCatching {
            serviceState?.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_CS,
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN,
            )?.isRegistered == true
        }.getOrDefault(false)
        val psRegistered = runCatching {
            serviceState?.getNetworkRegistrationInfo(
                NetworkRegistrationInfo.DOMAIN_PS,
                AccessNetworkConstants.TRANSPORT_TYPE_WWAN,
            )?.isRegistered == true
        }.getOrDefault(false)
        val imsRegistered: Boolean? = runCatching { subTm?.isImsRegistered }.getOrNull()
        val liveImsUnavailable = !csRegistered && (imsRegistered == false || (psRegistered && voiceState != ServiceState.STATE_IN_SERVICE))

        if (telCode == TelephonyDisconnectCause.IMS_ACCESS_BLOCKED ||
            telCode == TelephonyDisconnectCause.WIFI_LOST ||
            reasonUpper.contains("IMS") ||
            reasonUpper.contains("VOLTE") ||
            reasonUpper.contains("SIP") ||
            liveImsUnavailable
        ) {
            val msg = if (descText != null) {
                context.getString(R.string.incall_error_ims_with_detail, descText)
            } else {
                context.getString(R.string.incall_error_ims_unavailable)
            }
            return CallDisconnectError(
                title = title,
                message = msg,
                showNetworkSettings = true,
            )
        }

        // 5. Out of service / no cellular signal / no circuit available
        if (telCode == TelephonyDisconnectCause.OUT_OF_SERVICE ||
            telCode == TelephonyDisconnectCause.OUT_OF_NETWORK ||
            telCode == TelephonyDisconnectCause.SERVER_UNREACHABLE ||
            voiceState == ServiceState.STATE_OUT_OF_SERVICE ||
            reasonUpper.contains("OUT_OF_SERVICE")
        ) {
            return CallDisconnectError(
                title = title,
                message = context.getString(R.string.incall_error_no_signal_or_ims),
                showNetworkSettings = true,
            )
        }

        // 6. Invalid / unobtainable number
        if (telCode == TelephonyDisconnectCause.INVALID_NUMBER ||
            telCode == TelephonyDisconnectCause.UNOBTAINABLE_NUMBER
        ) {
            return CallDisconnectError(
                title = title,
                message = descText ?: context.getString(R.string.incall_error_invalid_number),
                showNetworkSettings = false,
            )
        }

        // 7. Call barred / FDN / restricted
        if (code == DisconnectCause.RESTRICTED ||
            telCode == TelephonyDisconnectCause.CALL_BARRED ||
            telCode == TelephonyDisconnectCause.FDN_BLOCKED ||
            telCode == TelephonyDisconnectCause.CS_RESTRICTED ||
            telCode == TelephonyDisconnectCause.CS_RESTRICTED_NORMAL ||
            telCode == TelephonyDisconnectCause.CS_RESTRICTED_EMERGENCY
        ) {
            return CallDisconnectError(
                title = title,
                message = descText ?: context.getString(R.string.incall_error_restricted),
                showNetworkSettings = false,
            )
        }

        // 8. Generic failure: show Telephony's own description if available, else explain no signal/IMS
        val fallbackDetail = descText
            ?: labelText?.takeUnless { it.equals(context.getString(R.string.incall_disconnect_error), ignoreCase = true) }
            ?: context.getString(R.string.incall_error_generic_network_hint)
        return CallDisconnectError(
            title = title,
            message = fallbackDetail,
            showNetworkSettings = true,
        )
    }

    private fun resolveSimMeta(context: Context?, details: Call.Details?): Triple<String?, Int?, Int?> {
        if (context == null || details?.accountHandle == null) return Triple(null, null, null)
        return runCatching {
            val handle = details.accountHandle
            val tm = context.getSystemService(TelecomManager::class.java)
            val account = tm?.getPhoneAccount(handle)
            val subMgr = context.getSystemService(SubscriptionManager::class.java)
            val subs = runCatching { subMgr?.activeSubscriptionInfoList.orEmpty() }
                .getOrDefault(emptyList())
            val matchingSub = subs.firstOrNull { sub ->
                handle.id == sub.subscriptionId.toString() ||
                    (!sub.iccId.isNullOrBlank() && handle.id.contains(sub.iccId))
            }
            val label = matchingSub?.displayName?.toString()?.takeIf { it.isNotBlank() }
                ?: account?.label?.toString()?.takeIf { it.isNotBlank() }
            val slot = matchingSub?.let { it.simSlotIndex + 1 }
            val defaultColor = when (slot) {
                1 -> 0xFF1A73E8.toInt()
                2 -> 0xFF00897B.toInt()
                null -> null
                else -> 0xFFE65100.toInt()
            }
            val accent = if (subs.size > 1) {
                defaultColor
            } else {
                matchingSub?.iconTint?.takeIf { it != 0 }
                    ?: account?.highlightColor?.takeIf { it != 0 }
                    ?: defaultColor
            }
            Triple(label, slot, accent)
        }.getOrDefault(Triple(null, null, null))
    }

    private fun lookupContactIfNeeded(id: String, call: Call) {
        val appCtx = inCallService?.applicationContext ?: return
        val number = extractNumber(call)
        if (number.isBlank()) return
        val alreadyLookedUp = resolvedContacts.containsKey(id)

        // Immediate 0ms local attribution & caller-ID resolution
        if (!resolvedLocations.containsKey(id)) {
            PhoneIntelligence.resolveAttribution(appCtx, number)?.let { loc ->
                resolvedLocations[id] = loc
            }
        }
        if (!resolvedCallerIds.containsKey(id)) {
            PhoneIntelligence.resolveCallerId(appCtx, number, isInContacts = alreadyLookedUp)?.let { cid ->
                resolvedCallerIds[id] = cid
            }
        }
        if (alreadyLookedUp) return

        contactLookupJobs.remove(id)?.cancel()
        val job = scope.launch {
            val lookup = if (appCtx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                runCatching {
                    val uri = Uri.withAppendedPath(
                        ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                        Uri.encode(number),
                    )
                    appCtx.contentResolver.query(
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
            } else {
                null
            }

            if (!idToCall.containsKey(id)) return@launch

            val isInContacts = lookup != null
            if (lookup != null) {
                resolvedContacts[id] = lookup
                CallNotificationManager.decodeAndCacheCircularBitmap(appCtx, lookup.photoUri)
            }
            val localCid = PhoneIntelligence.resolveCallerId(appCtx, number, isInContacts = isInContacts)
            if (localCid != null) {
                resolvedCallerIds[id] = localCid
            } else {
                resolvedCallerIds.remove(id)
            }
            withContext(Dispatchers.Main) {
                if (idToCall.containsKey(id)) {
                    publishState()
                }
            }

            // Live background online enrichment while ringing / active (strict privacy gates inside PhoneIntelligence)
            if (DialerPreferences.isOnlineLookupEnabled(appCtx)) {
                var changed = false
                if (PhoneIntelligence.fetchHlrGeoIfNeeded(appCtx, number)) {
                    if (!idToCall.containsKey(id)) return@launch
                    PhoneIntelligence.resolveAttribution(appCtx, number)?.let { loc ->
                        resolvedLocations[id] = loc
                        changed = true
                    }
                }
                if (!isInContacts && PhoneIntelligence.fetchOnlineCallerIdIfNeeded(appCtx, number, isInContacts = false)) {
                    if (!idToCall.containsKey(id)) return@launch
                    PhoneIntelligence.resolveCallerId(appCtx, number, isInContacts = false)?.let { cid ->
                        resolvedCallerIds[id] = cid
                        changed = true
                    }
                }
                if (changed) {
                    withContext(Dispatchers.Main) {
                        if (idToCall.containsKey(id)) {
                            publishState()
                        }
                    }
                }
            }
        }
        contactLookupJobs[id] = job
        job.invokeOnCompletion {
            contactLookupJobs.remove(id, job)
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun updateProximityWakeLock(state: InCallUiState) {
        val ctx = inCallService ?: return
        val primary = state.primaryCall
        val status = primary?.status
        val isVideoOrCrbt = primary?.isActiveFullVideoCall == true ||
            primary?.isShowingVideoCrbt == true
        val shouldHoldProximity = !isVideoOrCrbt &&
            state.currentEndpoint.type == AudioEndpointType.EARPIECE &&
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
        Call.STATE_NEW -> CallStatus.NEW
        Call.STATE_SELECT_PHONE_ACCOUNT -> CallStatus.SELECT_PHONE_ACCOUNT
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
        CallStatus.SELECT_PHONE_ACCOUNT -> 1
        CallStatus.ACTIVE -> 2
        CallStatus.DIALING -> 3
        CallStatus.CONNECTING -> 4
        CallStatus.HOLDING -> 5
        CallStatus.NEW -> 6
        CallStatus.DISCONNECTING -> 7
        CallStatus.DISCONNECTED -> 8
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
            name = endpointName.toString().trim(),
            type = mappedType,
            callEndpoint = this,
        )
    }

    private fun endpointSortOrder(type: AudioEndpointType): Int = when (type) {
        AudioEndpointType.BLUETOOTH -> 0
        AudioEndpointType.WIRED_HEADSET -> 1
        AudioEndpointType.EARPIECE -> 2
        AudioEndpointType.SPEAKER -> 3
        AudioEndpointType.STREAMING -> 4
        AudioEndpointType.UNKNOWN -> 5
    }

    @SuppressLint("MissingPermission")
    private fun extractBluetoothFriendlyName(device: BluetoothDevice): String = runCatching {
        device.alias?.takeIf { it.isNotBlank() }
            ?: device.name?.takeIf { it.isNotBlank() }
    }.getOrNull().orEmpty().trim()

    @Suppress("DEPRECATION")
    private fun mapLegacyRoute(route: Int): AudioEndpointType = when (route) {
        CallAudioState.ROUTE_SPEAKER -> AudioEndpointType.SPEAKER
        CallAudioState.ROUTE_BLUETOOTH -> AudioEndpointType.BLUETOOTH
        CallAudioState.ROUTE_WIRED_HEADSET -> AudioEndpointType.WIRED_HEADSET
        CallAudioState.ROUTE_EARPIECE -> AudioEndpointType.EARPIECE
        else -> AudioEndpointType.EARPIECE
    }
}
