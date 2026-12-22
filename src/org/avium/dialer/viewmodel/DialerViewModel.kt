package org.avium.dialer.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.net.Uri
import android.telecom.PhoneAccountHandle
import org.avium.dialer.telecom.CallRecorderManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.avium.dialer.R
import org.avium.dialer.data.CallHistoryRecord
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.ContactItem
import org.avium.dialer.data.DialerPreferences
import org.avium.dialer.data.DialerRepository
import org.avium.dialer.data.DialerTab
import org.avium.dialer.data.DialerUiState
import org.avium.dialer.data.PhoneIntelligence
import org.avium.dialer.data.PlaceCallResult
import org.avium.dialer.data.RecentsFilter
import org.avium.dialer.data.T9Matcher
import org.avium.dialer.telecom.CallDisconnectError

class DialerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = DialerRepository(appContext)

    private val _uiState = MutableStateFlow(
        DialerUiState(
            dialpadTonesEnabled = DialerPreferences.isDialpadTonesEnabled(appContext),
            showDurationOnRecents = DialerPreferences.isShowDurationOnRecentsEnabled(appContext),
            videoCrbtEnabled = DialerPreferences.isVideoCrbtEnabled(appContext),
            autoRecordEnabled = DialerPreferences.isAutoRecordEnabled(appContext),
            blockedCallNotifyEnabled = DialerPreferences.isBlockedCallNotifyEnabled(appContext),
            whitelistContactsEnabled = DialerPreferences.isWhitelistContactsEnabled(appContext),
            blockSpamRulesEnabled = DialerPreferences.isBlockSpamRulesEnabled(appContext),
            blockOverseasUnknownEnabled = DialerPreferences.isBlockOverseasUnknownEnabled(appContext),
            blockVirtualCarrierEnabled = DialerPreferences.isBlockVirtualCarrierEnabled(appContext),
            blockHiddenUnknownEnabled = DialerPreferences.isBlockHiddenUnknownEnabled(appContext),
            onlineLookupEnabled = DialerPreferences.isOnlineLookupEnabled(appContext),
            isHomeRegionCn = PhoneIntelligence.isHomeRegionChina(appContext),
            blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
            quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
        ),
    )
    val uiState: StateFlow<DialerUiState> = _uiState.asStateFlow()

    private val _snackbarMessageRes = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val snackbarMessageRes: SharedFlow<Int> = _snackbarMessageRes.asSharedFlow()

    private val _requestCallPermissionEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val requestCallPermissionEvent: SharedFlow<Unit> = _requestCallPermissionEvent.asSharedFlow()

    private data class PendingCallRequest(
        val number: String,
        val accountHandle: PhoneAccountHandle?,
        val isVideo: Boolean,
    )

    private var pendingCallAfterPermission: PendingCallRequest? = null
    private var refreshDebounceJob: Job? = null
    private var enrichmentJob: Job? = null
    private var callLogObserverRegistered = false
    private var contactsObserverRegistered = false

    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRefresh()
        }
    }

    init {
        refreshAll()
    }

    fun onResumeRefresh() {
        val isDefault = repository.isDefaultDialer()
        val hasPerms = repository.hasRequiredPermissions()
        _uiState.value = _uiState.value.copy(
            isDefaultDialer = isDefault,
            hasRequiredPermissions = hasPerms,
            dialpadTonesEnabled = DialerPreferences.isDialpadTonesEnabled(appContext),
            showDurationOnRecents = DialerPreferences.isShowDurationOnRecentsEnabled(appContext),
            videoCrbtEnabled = DialerPreferences.isVideoCrbtEnabled(appContext),
            autoRecordEnabled = DialerPreferences.isAutoRecordEnabled(appContext),
            blockedCallNotifyEnabled = DialerPreferences.isBlockedCallNotifyEnabled(appContext),
            whitelistContactsEnabled = DialerPreferences.isWhitelistContactsEnabled(appContext),
            blockSpamRulesEnabled = DialerPreferences.isBlockSpamRulesEnabled(appContext),
            blockOverseasUnknownEnabled = DialerPreferences.isBlockOverseasUnknownEnabled(appContext),
            blockVirtualCarrierEnabled = DialerPreferences.isBlockVirtualCarrierEnabled(appContext),
            blockHiddenUnknownEnabled = DialerPreferences.isBlockHiddenUnknownEnabled(appContext),
            onlineLookupEnabled = DialerPreferences.isOnlineLookupEnabled(appContext),
            isHomeRegionCn = PhoneIntelligence.isHomeRegionChina(appContext),
            blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
            quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
            canManageBlockedNumbers = repository.canManageBlockedNumbers(),
        )
        registerObserversIfPermitted()
        refreshAll()
        if (_uiState.value.selectedTab == DialerTab.RECENTS) {
            markMissedCallsRead()
        }
    }

    fun onPermissionsResult() {
        onResumeRefresh()
        val pending = pendingCallAfterPermission
        if (pending != null) {
            pendingCallAfterPermission = null
            if (repository.hasCallPhonePermission()) {
                initiateCall(pending.number, pending.accountHandle, isVideo = pending.isVideo)
            } else {
                _snackbarMessageRes.tryEmit(R.string.call_permission_needed)
            }
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            val isDefault = repository.isDefaultDialer()
            val hasPerms = repository.hasRequiredPermissions()
            val canBlock = repository.canManageBlockedNumbers()
            _uiState.value = _uiState.value.copy(
                isDefaultDialer = isDefault,
                hasRequiredPermissions = hasPerms,
                canManageBlockedNumbers = canBlock,
                isLoading = true,
            )
            registerObserversIfPermitted()

            val sims = repository.loadSimAccounts()
            val contacts = repository.loadContacts()
            val logs = repository.loadCallLogs(sims, contacts)
            val favorites = contacts.filter { it.isStarred }
            val blocked = if (canBlock) {
                repository.loadBlockedNumbers()
            } else {
                emptyList()
            }

            val cur = _uiState.value
            val mergedFiltered = filterLogs(logs, cur.recentsFilter, cur.searchQuery)
            val refreshedDetail = cur.selectedCallDetail?.let { open ->
                mergedFiltered.firstOrNull { candidate ->
                    candidate.id == open.id || open.groupedIds.any { id -> id in candidate.groupedIds }
                }
            }
            _uiState.value = cur.copy(
                simAccounts = sims,
                callLogs = logs,
                filteredCallLogs = mergedFiltered,
                selectedCallDetail = refreshedDetail,
                contacts = contacts,
                filteredContacts = filterContacts(contacts, cur.searchQuery),
                favorites = favorites,
                filteredFavorites = filterContacts(favorites, cur.searchQuery),
                t9Matches = T9Matcher.match(cur.dialpadInput, contacts, logs),
                blockedNumbers = blocked,
                blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
                isHomeRegionCn = PhoneIntelligence.isHomeRegionChina(appContext),
                isLoading = false,
            )
            triggerBackgroundOnlineEnrichment(logs)
        }
    }

    fun selectTab(tab: DialerTab) {
        _uiState.value = _uiState.value.copy(selectedTab = tab)
        if (tab == DialerTab.RECENTS) {
            markMissedCallsRead()
        }
    }

    fun markMissedCallsRead() {
        viewModelScope.launch {
            repository.markMissedCallsRead()
        }
    }

    fun setSearchQuery(query: String) {
        val cur = _uiState.value
        _uiState.value = cur.copy(
            searchQuery = query,
            filteredCallLogs = filterLogs(cur.callLogs, cur.recentsFilter, query),
            filteredContacts = filterContacts(cur.contacts, query),
            filteredFavorites = filterContacts(cur.favorites, query),
        )
    }

    fun setRecentsFilter(filter: RecentsFilter) {
        val cur = _uiState.value
        _uiState.value = cur.copy(
            recentsFilter = filter,
            filteredCallLogs = filterLogs(cur.callLogs, filter, cur.searchQuery),
        )
    }

    fun openDialpad(prefillNumber: String? = null) {
        val cur = _uiState.value
        val nextDigits = if (prefillNumber != null) {
            sanitizeDialpadString(prefillNumber)
        } else {
            cur.dialpadInput
        }
        _uiState.value = cur.copy(
            isDialpadOpen = true,
            dialpadInput = nextDigits,
            t9Matches = T9Matcher.match(nextDigits, cur.contacts, cur.callLogs),
        )
    }

    fun closeDialpad() {
        _uiState.value = _uiState.value.copy(isDialpadOpen = false)
    }

    fun appendDialpadDigit(digit: String) {
        val cur = _uiState.value
        if (cur.dialpadInput.length >= 32) return
        val next = cur.dialpadInput + digit
        if (repository.handleAutoTriggerCodeIfMatched(next)) {
            _uiState.value = cur.copy(
                dialpadInput = "",
                t9Matches = emptyList(),
            )
            return
        }
        _uiState.value = cur.copy(
            dialpadInput = next,
            t9Matches = T9Matcher.match(next, cur.contacts, cur.callLogs),
        )
    }

    fun setDialpadInput(digits: String) {
        val sanitized = sanitizeDialpadString(digits)
        val cur = _uiState.value
        _uiState.value = cur.copy(
            dialpadInput = sanitized,
            t9Matches = T9Matcher.match(sanitized, cur.contacts, cur.callLogs),
        )
    }

    fun backspaceDialpad() {
        val cur = _uiState.value
        if (cur.dialpadInput.isEmpty()) return
        val next = cur.dialpadInput.dropLast(1)
        _uiState.value = cur.copy(
            dialpadInput = next,
            t9Matches = T9Matcher.match(next, cur.contacts, cur.callLogs),
        )
    }

    fun clearDialpad() {
        val cur = _uiState.value
        _uiState.value = cur.copy(
            dialpadInput = "",
            t9Matches = emptyList(),
        )
    }

    fun initiateCallForContact(contact: ContactItem) {
        if (contact.allNumbers.size > 1) {
            _uiState.value = _uiState.value.copy(pendingContactNumberPicker = contact)
        } else {
            initiateCall(contact.primaryNumber)
        }
    }

    fun dismissContactNumberPicker() {
        _uiState.value = _uiState.value.copy(pendingContactNumberPicker = null)
    }

    fun initiateCallWithSimPicker(number: String, isVideo: Boolean = false) {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) {
            initiateCall(trimmed, isVideo = isVideo)
            return
        }
        val bypassSimPicker = repository.isEmergencyNumber(trimmed) ||
            repository.isMmiOrUssdCode(trimmed)
        if (_uiState.value.simAccounts.size > 1 && !bypassSimPicker) {
            _uiState.value = _uiState.value.copy(
                pendingSimCallNumber = trimmed,
                pendingSimCallIsVideo = isVideo,
            )
        } else {
            initiateCall(trimmed, isVideo = isVideo)
        }
    }

    fun initiateVideoCall(number: String, explicitAccount: PhoneAccountHandle? = null) {
        initiateCall(number, explicitAccount, isVideo = true)
    }

    fun initiateCall(
        number: String,
        explicitAccount: PhoneAccountHandle? = null,
        isVideo: Boolean = false,
    ) {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) {
            // Redial last outgoing or recent number if dialpad input is empty.
            val lastOutgoing = _uiState.value.callLogs.firstOrNull {
                it.callType == CallLog.Calls.OUTGOING_TYPE && it.hasCallableNumber
            }?.number
            val lastNumber = lastOutgoing
                ?: _uiState.value.callLogs.firstOrNull { it.hasCallableNumber }?.number
            if (!lastNumber.isNullOrBlank()) {
                setDialpadInput(lastNumber)
            }
            return
        }

        val sims = _uiState.value.simAccounts
        val bypassSimPicker = repository.isEmergencyNumber(trimmed) ||
            repository.isMmiOrUssdCode(trimmed)
        val resolvedAccount = explicitAccount ?: if (!bypassSimPicker && sims.size > 1) {
            val defaultSim = repository.getDefaultOutgoingAccount()
            if (defaultSim == null) {
                _uiState.value = _uiState.value.copy(
                    pendingSimCallNumber = trimmed,
                    pendingSimCallIsVideo = isVideo,
                )
                return
            }
            defaultSim
        } else {
            null
        }

        executePlaceCall(trimmed, resolvedAccount, isVideo = isVideo, bypassPreCallCheck = false)
    }

    private fun executePlaceCall(
        trimmed: String,
        resolvedAccount: PhoneAccountHandle?,
        isVideo: Boolean,
        bypassPreCallCheck: Boolean,
    ) {
        val isEmergency = repository.isEmergencyNumber(trimmed)
        val isMmi = repository.isMmiOrUssdCode(trimmed)
        if (!bypassPreCallCheck && !isEmergency && !isMmi) {
            val diag = repository.diagnosePreCallNetwork(resolvedAccount)
            if (diag != null) {
                _uiState.value = _uiState.value.copy(
                    pendingSimCallNumber = null,
                    pendingSimCallIsVideo = false,
                    preCallError = diag,
                    pendingForceCallNumber = if (diag.canRetryAnyway) trimmed else null,
                    pendingForceCallAccount = if (diag.canRetryAnyway) resolvedAccount else null,
                    pendingForceCallIsVideo = if (diag.canRetryAnyway) isVideo else false,
                )
                return
            }
        }

        when (repository.placeCall(trimmed, resolvedAccount, isVideo = isVideo)) {
            PlaceCallResult.PLACED, PlaceCallResult.HANDED_OFF_EMERGENCY -> {
                _uiState.value = _uiState.value.copy(
                    pendingSimCallNumber = null,
                    pendingSimCallIsVideo = false,
                    pendingContactNumberPicker = null,
                    preCallError = null,
                    pendingForceCallNumber = null,
                    pendingForceCallAccount = null,
                    pendingForceCallIsVideo = false,
                    isDialpadOpen = false,
                    dialpadInput = "",
                    t9Matches = emptyList(),
                )
            }
            PlaceCallResult.PERMISSION_REQUIRED -> {
                pendingCallAfterPermission = PendingCallRequest(trimmed, resolvedAccount, isVideo)
                _uiState.value = _uiState.value.copy(
                    pendingSimCallNumber = null,
                    pendingSimCallIsVideo = false,
                )
                _requestCallPermissionEvent.tryEmit(Unit)
            }
            PlaceCallResult.FAILED -> {
                if (isEmergency) {
                    _uiState.value = _uiState.value.copy(
                        pendingSimCallNumber = null,
                        pendingSimCallIsVideo = false,
                        preCallError = CallDisconnectError(
                            title = appContext.getString(R.string.incall_error_dialog_title),
                            message = appContext.getString(R.string.emergency_handoff_failed),
                            showNetworkSettings = false,
                            canRetryAnyway = false,
                        ),
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        pendingSimCallNumber = null,
                        pendingSimCallIsVideo = false,
                    )
                    _snackbarMessageRes.tryEmit(R.string.call_failed_message)
                }
            }
        }
    }

    fun dismissPreCallError() {
        _uiState.value = _uiState.value.copy(
            preCallError = null,
            pendingForceCallNumber = null,
            pendingForceCallAccount = null,
            pendingForceCallIsVideo = false,
        )
    }

    fun confirmRetryPreCallAnyway() {
        val cur = _uiState.value
        val num = cur.pendingForceCallNumber ?: return
        val acc = cur.pendingForceCallAccount
        val vid = cur.pendingForceCallIsVideo
        dismissPreCallError()
        executePlaceCall(num, acc, isVideo = vid, bypassPreCallCheck = true)
    }

    fun confirmSimCall(handle: PhoneAccountHandle) {
        val number = _uiState.value.pendingSimCallNumber ?: return
        val isVideo = _uiState.value.pendingSimCallIsVideo
        _uiState.value = _uiState.value.copy(
            pendingSimCallNumber = null,
            pendingSimCallIsVideo = false,
        )
        initiateCall(number, handle, isVideo = isVideo)
    }

    fun dismissSimPicker() {
        _uiState.value = _uiState.value.copy(
            pendingSimCallNumber = null,
            pendingSimCallIsVideo = false,
        )
    }

    fun callVoicemail() {
        when (repository.placeVoicemailCall()) {
            PlaceCallResult.PLACED, PlaceCallResult.HANDED_OFF_EMERGENCY -> {
                _snackbarMessageRes.tryEmit(R.string.dialpad_voicemail_hint)
                _uiState.value = _uiState.value.copy(isDialpadOpen = false)
            }
            PlaceCallResult.PERMISSION_REQUIRED -> {
                _requestCallPermissionEvent.tryEmit(Unit)
            }
            PlaceCallResult.FAILED -> {
                _snackbarMessageRes.tryEmit(R.string.dialpad_no_voicemail)
            }
        }
    }

    fun toggleStarContact(contact: ContactItem) {
        val nextStarred = !contact.isStarred
        applyStarredLocally(contact.id, nextStarred)
        viewModelScope.launch {
            val ok = repository.setContactStarred(contact.id, nextStarred)
            if (ok) {
                _snackbarMessageRes.tryEmit(
                    if (nextStarred) R.string.favorite_added else R.string.favorite_removed,
                )
            } else {
                applyStarredLocally(contact.id, contact.isStarred)
            }
        }
    }

    private fun applyStarredLocally(contactId: Long, starred: Boolean) {
        val cur = _uiState.value
        val updatedContacts = cur.contacts.map { item ->
            if (item.id == contactId) item.copy(isStarred = starred) else item
        }
        val updatedFavorites = updatedContacts.filter { it.isStarred }
        val updatedPicker = cur.pendingContactNumberPicker?.let { picker ->
            if (picker.id == contactId) picker.copy(isStarred = starred) else picker
        }
        _uiState.value = cur.copy(
            contacts = updatedContacts,
            filteredContacts = filterContacts(updatedContacts, cur.searchQuery),
            favorites = updatedFavorites,
            filteredFavorites = filterContacts(updatedFavorites, cur.searchQuery),
            pendingContactNumberPicker = updatedPicker,
        )
    }

    fun openCallDetail(entry: CallLogEntry) {
        val existingTag = if (entry.hasCallableNumber) {
            DialerPreferences.getCustomNumberTag(appContext, entry.number)
        } else {
            null
        }
        _uiState.value = _uiState.value.copy(
            selectedCallDetail = entry,
            selectedCallIsBlocked = false,
            selectedCallUserTag = existingTag,
        )
        if (!entry.hasCallableNumber) return
        viewModelScope.launch {
            val blocked = repository.isNumberBlocked(entry.number)
            if (_uiState.value.selectedCallDetail?.id == entry.id) {
                _uiState.value = _uiState.value.copy(selectedCallIsBlocked = blocked)
            }
            if (DialerPreferences.isOnlineLookupEnabled(appContext)) {
                val isSaved = !entry.lookupUri.isNullOrBlank()
                val hlrChanged = PhoneIntelligence.fetchHlrGeoIfNeeded(appContext, entry.number)
                val cidChanged = if (!isSaved) {
                    PhoneIntelligence.fetchOnlineCallerIdIfNeeded(appContext, entry.number, isInContacts = false)
                } else {
                    false
                }
                if (hlrChanged || cidChanged) {
                    reapplyIntelligenceLocally()
                }
            }
        }
    }

    fun closeCallDetail() {
        _uiState.value = _uiState.value.copy(
            selectedCallDetail = null,
            selectedCallUserTag = null,
        )
    }

    fun saveCustomNumberTag(number: String, label: String, isSpam: Boolean, alsoBlock: Boolean) {
        if (number.isBlank() || label.isBlank()) return
        val saved = DialerPreferences.setCustomNumberTag(appContext, number, label, isSpam)
        if (!saved) return
        reapplyIntelligenceLocally()
        _snackbarMessageRes.tryEmit(R.string.tag_saved_toast)
        if (alsoBlock) {
            viewModelScope.launch {
                val ok = repository.blockNumber(number)
                if (ok) {
                    val updated = repository.loadBlockedNumbers()
                    val isCurrent = _uiState.value.selectedCallDetail?.number == number
                    _uiState.value = _uiState.value.copy(
                        blockedNumbers = updated,
                        selectedCallIsBlocked = if (isCurrent) true else _uiState.value.selectedCallIsBlocked,
                    )
                }
            }
        }
    }

    fun clearCustomNumberTag(number: String) {
        if (number.isBlank()) return
        if (DialerPreferences.clearCustomNumberTag(appContext, number)) {
            reapplyIntelligenceLocally()
            _snackbarMessageRes.tryEmit(R.string.tag_cleared_toast)
        }
    }

    fun toggleBlockSelectedNumber() {
        val detail = _uiState.value.selectedCallDetail ?: return
        val currentlyBlocked = _uiState.value.selectedCallIsBlocked
        viewModelScope.launch {
            val success = if (currentlyBlocked) {
                repository.unblockNumber(detail.number)
            } else {
                repository.blockNumber(detail.number)
            }
            if (success) {
                val updatedBlocked = if (repository.canManageBlockedNumbers()) {
                    repository.loadBlockedNumbers()
                } else {
                    _uiState.value.blockedNumbers
                }
                _uiState.value = _uiState.value.copy(
                    selectedCallIsBlocked = !currentlyBlocked,
                    blockedNumbers = updatedBlocked,
                )
                _snackbarMessageRes.tryEmit(
                    if (currentlyBlocked) R.string.detail_number_unblocked
                    else R.string.detail_number_blocked,
                )
            } else {
                _snackbarMessageRes.tryEmit(R.string.detail_block_requires_default)
            }
        }
    }

    fun deleteSelectedCallLog() {
        val detail = _uiState.value.selectedCallDetail ?: return
        viewModelScope.launch {
            val ok = repository.deleteCallLogEntries(detail.groupedIds)
            _uiState.value = _uiState.value.copy(selectedCallDetail = null)
            if (ok) {
                _snackbarMessageRes.tryEmit(R.string.detail_entry_deleted)
                refreshAll()
            }
        }
    }

    fun deleteSingleCallLogRecord(recordId: Long) {
        viewModelScope.launch {
            val ok = repository.deleteCallLogEntry(recordId)
            if (ok) {
                _snackbarMessageRes.tryEmit(R.string.detail_entry_deleted)
                refreshAll()
            }
        }
    }

    // Settings management
    fun openSettings() {
        val canBlock = repository.canManageBlockedNumbers()
        _uiState.value = _uiState.value.copy(
            isSettingsOpen = true,
            canManageBlockedNumbers = canBlock,
            dialpadTonesEnabled = DialerPreferences.isDialpadTonesEnabled(appContext),
            showDurationOnRecents = DialerPreferences.isShowDurationOnRecentsEnabled(appContext),
            videoCrbtEnabled = DialerPreferences.isVideoCrbtEnabled(appContext),
            autoRecordEnabled = DialerPreferences.isAutoRecordEnabled(appContext),
            whitelistContactsEnabled = DialerPreferences.isWhitelistContactsEnabled(appContext),
            blockSpamRulesEnabled = DialerPreferences.isBlockSpamRulesEnabled(appContext),
            blockOverseasUnknownEnabled = DialerPreferences.isBlockOverseasUnknownEnabled(appContext),
            blockVirtualCarrierEnabled = DialerPreferences.isBlockVirtualCarrierEnabled(appContext),
            blockHiddenUnknownEnabled = DialerPreferences.isBlockHiddenUnknownEnabled(appContext),
            onlineLookupEnabled = DialerPreferences.isOnlineLookupEnabled(appContext),
            isHomeRegionCn = PhoneIntelligence.isHomeRegionChina(appContext),
            blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
            quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
        )
        if (canBlock) {
            viewModelScope.launch {
                val blocked = repository.loadBlockedNumbers()
                _uiState.value = _uiState.value.copy(blockedNumbers = blocked)
            }
        }
        refreshCallRecordings()
    }

    fun closeSettings() {
        _uiState.value = _uiState.value.copy(isSettingsOpen = false)
    }

    fun openBlockedManager() {
        val canBlock = repository.canManageBlockedNumbers()
        _uiState.value = _uiState.value.copy(
            isBlockedManagerOpen = true,
            canManageBlockedNumbers = canBlock,
            blockedCallNotifyEnabled = DialerPreferences.isBlockedCallNotifyEnabled(appContext),
            whitelistContactsEnabled = DialerPreferences.isWhitelistContactsEnabled(appContext),
            blockSpamRulesEnabled = DialerPreferences.isBlockSpamRulesEnabled(appContext),
            blockOverseasUnknownEnabled = DialerPreferences.isBlockOverseasUnknownEnabled(appContext),
            blockVirtualCarrierEnabled = DialerPreferences.isBlockVirtualCarrierEnabled(appContext),
            blockHiddenUnknownEnabled = DialerPreferences.isBlockHiddenUnknownEnabled(appContext),
            isHomeRegionCn = PhoneIntelligence.isHomeRegionChina(appContext),
            blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
        )
        if (canBlock) {
            viewModelScope.launch {
                val blocked = repository.loadBlockedNumbers()
                _uiState.value = _uiState.value.copy(blockedNumbers = blocked)
            }
        }
    }

    fun closeBlockedManager() {
        _uiState.value = _uiState.value.copy(isBlockedManagerOpen = false)
    }

    fun setBlockedCallNotifyEnabled(enabled: Boolean) {
        DialerPreferences.setBlockedCallNotifyEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(blockedCallNotifyEnabled = enabled)
    }

    fun setDialpadTonesEnabled(enabled: Boolean) {
        DialerPreferences.setDialpadTonesEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(dialpadTonesEnabled = enabled)
    }

    fun setShowDurationOnRecents(enabled: Boolean) {
        DialerPreferences.setShowDurationOnRecentsEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(showDurationOnRecents = enabled)
    }

    fun setVideoCrbtEnabled(enabled: Boolean) {
        DialerPreferences.setVideoCrbtEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(videoCrbtEnabled = enabled)
    }

    fun setAutoRecordEnabled(enabled: Boolean) {
        DialerPreferences.setAutoRecordEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(autoRecordEnabled = enabled)
    }

    fun setWhitelistContactsEnabled(enabled: Boolean) {
        DialerPreferences.setWhitelistContactsEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(whitelistContactsEnabled = enabled)
    }

    fun setBlockSpamRulesEnabled(enabled: Boolean) {
        DialerPreferences.setBlockSpamRulesEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(blockSpamRulesEnabled = enabled)
    }

    fun setBlockOverseasUnknownEnabled(enabled: Boolean) {
        DialerPreferences.setBlockOverseasUnknownEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(blockOverseasUnknownEnabled = enabled)
    }

    fun setBlockVirtualCarrierEnabled(enabled: Boolean) {
        DialerPreferences.setBlockVirtualCarrierEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(blockVirtualCarrierEnabled = enabled)
    }

    fun setBlockHiddenUnknownEnabled(enabled: Boolean) {
        DialerPreferences.setBlockHiddenUnknownEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(blockHiddenUnknownEnabled = enabled)
    }

    fun setOnlineLookupEnabled(enabled: Boolean) {
        DialerPreferences.setOnlineLookupEnabled(appContext, enabled)
        _uiState.value = _uiState.value.copy(onlineLookupEnabled = enabled)
        reapplyIntelligenceLocally()
        if (enabled) {
            triggerBackgroundOnlineEnrichment(_uiState.value.callLogs)
        }
    }

    private fun reapplyIntelligenceLocally() {
        val cur = _uiState.value
        val updatedLogs = cur.callLogs.map { entry ->
            if (!entry.hasCallableNumber) {
                entry
            } else {
                val isSaved = !entry.lookupUri.isNullOrBlank()
                val newGeo = PhoneIntelligence.resolveAttribution(appContext, entry.number, entry.rawGeocodedLocation)
                val newCid = PhoneIntelligence.resolveCallerId(appContext, entry.number, isInContacts = isSaved)
                entry.copy(geocodedLocation = newGeo, callerId = newCid)
            }
        }
        val mergedFiltered = filterLogs(updatedLogs, cur.recentsFilter, cur.searchQuery)
        val refreshedDetail = cur.selectedCallDetail?.let { open ->
            mergedFiltered.firstOrNull { candidate ->
                candidate.id == open.id || open.groupedIds.any { id -> id in candidate.groupedIds }
            } ?: open.copy(
                geocodedLocation = PhoneIntelligence.resolveAttribution(appContext, open.number, open.rawGeocodedLocation),
                callerId = PhoneIntelligence.resolveCallerId(appContext, open.number, isInContacts = !open.lookupUri.isNullOrBlank()),
            )
        }
        val refreshedTag = refreshedDetail?.takeIf { it.hasCallableNumber }?.let {
            DialerPreferences.getCustomNumberTag(appContext, it.number)
        }
        _uiState.value = cur.copy(
            callLogs = updatedLogs,
            filteredCallLogs = mergedFiltered,
            selectedCallDetail = refreshedDetail,
            selectedCallUserTag = refreshedTag,
        )
    }

    private fun triggerBackgroundOnlineEnrichment(logs: List<CallLogEntry>) {
        if (!DialerPreferences.isOnlineLookupEnabled(appContext)) return
        enrichmentJob?.cancel()
        enrichmentJob = viewModelScope.launch(Dispatchers.IO) {
            val hlrNumbers = LinkedHashSet<String>()
            val unknownCallerNumbers = LinkedHashSet<String>()
            for (entry in logs) {
                if (!entry.hasCallableNumber) continue
                val num = entry.number
                if (hlrNumbers.size < 15 && PhoneIntelligence.needsHlrLookup(appContext, num, entry.rawGeocodedLocation)) {
                    hlrNumbers.add(num)
                }
                val isSaved = !entry.lookupUri.isNullOrBlank()
                if (unknownCallerNumbers.size < 10 &&
                    PhoneIntelligence.canQueryOnlineCallerId(appContext, num, isInContacts = isSaved)
                ) {
                    unknownCallerNumbers.add(num)
                }
                if (hlrNumbers.size >= 15 && unknownCallerNumbers.size >= 10) break
            }
            if (hlrNumbers.isEmpty() && unknownCallerNumbers.isEmpty()) return@launch

            var anyUpdated = false
            for (chunk in hlrNumbers.chunked(3)) {
                val results = coroutineScope {
                    chunk.map { num -> async { PhoneIntelligence.fetchHlrGeoIfNeeded(appContext, num) } }.awaitAll()
                }
                if (results.any { it }) anyUpdated = true
            }
            for (chunk in unknownCallerNumbers.chunked(3)) {
                val results = coroutineScope {
                    chunk.map { num ->
                        async { PhoneIntelligence.fetchOnlineCallerIdIfNeeded(appContext, num, isInContacts = false) }
                    }.awaitAll()
                }
                if (results.any { it }) anyUpdated = true
            }
            if (anyUpdated) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    reapplyIntelligenceLocally()
                }
            }
        }
    }

    fun addQuickReply(text: String) {
        if (DialerPreferences.addQuickReplyMessage(appContext, text)) {
            _uiState.value = _uiState.value.copy(
                quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
            )
        }
    }

    fun updateQuickReply(index: Int, text: String) {
        DialerPreferences.setQuickReplyMessage(appContext, index, text)
        _uiState.value = _uiState.value.copy(
            quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
        )
    }

    fun removeQuickReply(index: Int) {
        if (DialerPreferences.removeQuickReplyMessage(appContext, index)) {
            _uiState.value = _uiState.value.copy(
                quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
            )
        }
    }

    fun resetQuickReplies() {
        DialerPreferences.resetQuickReplyMessages(appContext)
        _uiState.value = _uiState.value.copy(
            quickReplies = DialerPreferences.getQuickReplyMessages(appContext),
        )
    }

    fun addBlockedNumber(number: String) {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val ok = repository.blockNumber(trimmed)
            if (ok) {
                val updated = repository.loadBlockedNumbers()
                _uiState.value = _uiState.value.copy(blockedNumbers = updated)
                _snackbarMessageRes.tryEmit(R.string.detail_number_blocked)
            } else {
                _snackbarMessageRes.tryEmit(R.string.detail_block_requires_default)
            }
        }
    }

    fun removeBlockedNumber(number: String) {
        viewModelScope.launch {
            val ok = repository.unblockNumber(number)
            if (ok) {
                val updated = repository.loadBlockedNumbers()
                _uiState.value = _uiState.value.copy(blockedNumbers = updated)
                _snackbarMessageRes.tryEmit(R.string.detail_number_unblocked)
            }
        }
    }

    fun addBlockedPrefix(rawPrefix: String) {
        val normalized = DialerPreferences.normalizePrefix(rawPrefix)
        if (normalized.length < DialerPreferences.MIN_BLOCKED_PREFIX_LENGTH) {
            _snackbarMessageRes.tryEmit(R.string.blocked_prefix_too_short)
            return
        }
        val added = DialerPreferences.addBlockedPrefix(appContext, normalized)
        _uiState.value = _uiState.value.copy(
            blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
        )
        if (added) {
            _snackbarMessageRes.tryEmit(R.string.blocked_prefix_added)
        }
    }

    fun removeBlockedPrefix(prefix: String) {
        if (DialerPreferences.removeBlockedPrefix(appContext, prefix)) {
            _uiState.value = _uiState.value.copy(
                blockedPrefixes = DialerPreferences.getBlockedPrefixes(appContext).sorted(),
            )
            _snackbarMessageRes.tryEmit(R.string.blocked_prefix_removed)
        }
    }

    fun clearAllCallLogs() {
        viewModelScope.launch {
            val ok = repository.clearAllCallLogs()
            if (ok) {
                _snackbarMessageRes.tryEmit(R.string.settings_history_cleared)
                refreshAll()
            }
        }
    }

    private fun filterLogs(
        logs: List<CallLogEntry>,
        filter: RecentsFilter,
        query: String,
    ): List<CallLogEntry> {
        val byType = when (filter) {
            RecentsFilter.ALL -> logs
            RecentsFilter.MISSED -> logs.filter { it.callType == CallLog.Calls.MISSED_TYPE }
            RecentsFilter.OUTGOING -> logs.filter { it.callType == CallLog.Calls.OUTGOING_TYPE }
            RecentsFilter.INCOMING -> logs.filter { it.callType == CallLog.Calls.INCOMING_TYPE }
            RecentsFilter.BLOCKED -> logs.filter { it.callType == CallLog.Calls.BLOCKED_TYPE }
        }
        val q = query.trim()
        val matched = if (q.isEmpty()) {
            byType
        } else {
            byType.filter {
                T9Matcher.matchesTextQuery(
                    displayName = it.cachedName ?: it.displayTitle,
                    rawNumbers = listOf(it.number, it.formattedNumber),
                    rawQuery = q,
                    extraText = listOfNotNull(it.geocodedLocation, it.callerId?.label).joinToString(" "),
                )
            }
        }
        return mergeCallsByNumber(matched)
    }

    private fun mergeCallsByNumber(entries: List<CallLogEntry>): List<CallLogEntry> {
        if (entries.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<String, MutableList<CallLogEntry>>(entries.size)
        for (entry in entries) {
            val key = mergeKeyFor(entry)
            grouped.getOrPut(key) { ArrayList(4) }.add(entry)
        }
        val merged = ArrayList<CallLogEntry>(grouped.size)
        for (bucket in grouped.values) {
            val newest = bucket.first()
            if (bucket.size == 1) {
                merged.add(newest)
            } else {
                val cachedName = newest.cachedName?.takeIf { it.isNotBlank() }
                    ?: bucket.firstNotNullOfOrNull { it.cachedName?.takeIf { n -> n.isNotBlank() } }
                val photoUri = newest.photoUri?.takeIf { it.isNotBlank() }
                    ?: bucket.firstNotNullOfOrNull { it.photoUri?.takeIf { u -> u.isNotBlank() } }
                val lookupUri = newest.lookupUri?.takeIf { it.isNotBlank() }
                    ?: bucket.firstNotNullOfOrNull { it.lookupUri?.takeIf { u -> u.isNotBlank() } }
                val geocodedLocation = newest.geocodedLocation?.takeIf { it.isNotBlank() }
                    ?: bucket.firstNotNullOfOrNull { it.geocodedLocation?.takeIf { g -> g.isNotBlank() } }
                val rawGeocodedLocation = newest.rawGeocodedLocation?.takeIf { it.isNotBlank() }
                    ?: bucket.firstNotNullOfOrNull { it.rawGeocodedLocation?.takeIf { g -> g.isNotBlank() } }
                val callerId = newest.callerId ?: bucket.firstNotNullOfOrNull { it.callerId }
                val records = bucket.map { item ->
                    CallHistoryRecord(
                        id = item.id,
                        callType = item.callType,
                        dateMillis = item.dateMillis,
                        durationSeconds = item.durationSeconds,
                        simLabel = item.simLabel,
                        geocodedLocation = item.geocodedLocation,
                        simSlotIndex = item.simSlotIndex,
                        simAccentColor = item.simAccentColor,
                    )
                }
                merged.add(
                    newest.copy(
                        cachedName = cachedName,
                        photoUri = photoUri,
                        lookupUri = lookupUri,
                        geocodedLocation = geocodedLocation,
                        rawGeocodedLocation = rawGeocodedLocation,
                        callerId = callerId,
                        groupCount = records.size,
                        groupedIds = bucket.map { it.id },
                        historyRecords = records,
                    ),
                )
            }
        }
        return merged
    }

    private fun mergeKeyFor(entry: CallLogEntry): String {
        if (!entry.hasCallableNumber) return "non_callable_${entry.id}"
        val digits = T9Matcher.normalizeChinaPhoneDigits(entry.number)
        if (digits.isEmpty()) {
            val raw = entry.number.trim()
            return if (raw.isNotEmpty()) "raw_$raw" else "non_callable_${entry.id}"
        }
        return if (digits.length > 11) digits.takeLast(11) else digits
    }

    private fun filterContacts(
        contacts: List<ContactItem>,
        query: String,
    ): List<ContactItem> {
        val q = query.trim()
        if (q.isEmpty()) return contacts
        return contacts.filter { c ->
            T9Matcher.matchesTextQuery(
                displayName = c.displayName,
                rawNumbers = c.allNumbers,
                rawQuery = q,
            )
        }
    }

    private fun scheduleRefresh() {
        refreshDebounceJob?.cancel()
        refreshDebounceJob = viewModelScope.launch {
            delay(250)
            refreshAll()
        }
    }

    private fun sanitizeDialpadString(digits: String): String =
        digits.filter { it.isDigit() || it in setOf('+', '*', '#', ',', ';', '-', ' ') }.take(32)

    private fun registerObserversIfPermitted() {
        val cr = appContext.contentResolver
        if (!callLogObserverRegistered && repository.hasCallLogPermission()) {
            runCatching {
                cr.registerContentObserver(CallLog.Calls.CONTENT_URI, true, contentObserver)
                callLogObserverRegistered = true
            }
        }
        if (!contactsObserverRegistered && repository.hasContactsPermission()) {
            runCatching {
                cr.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, contentObserver)
                contactsObserverRegistered = true
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (callLogObserverRegistered || contactsObserverRegistered) {
            runCatching {
                appContext.contentResolver.unregisterContentObserver(contentObserver)
            }
            callLogObserverRegistered = false
            contactsObserverRegistered = false
        }
    }

    fun refreshCallRecordings() {
        viewModelScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                CallRecorderManager.listRecordings(appContext)
            }
            _uiState.value = _uiState.value.copy(callRecordings = list)
        }
    }

    fun deleteCallRecording(uri: Uri) {
        viewModelScope.launch {
            val deleted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                CallRecorderManager.deleteRecording(appContext, uri)
            }
            if (deleted) {
                refreshCallRecordings()
                _snackbarMessageRes.tryEmit(R.string.recording_deleted)
            }
        }
    }
}
