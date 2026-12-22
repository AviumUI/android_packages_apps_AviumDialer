package org.avium.dialer.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.avium.dialer.R
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.ContactItem
import org.avium.dialer.data.DialerRepository
import org.avium.dialer.data.DialerTab
import org.avium.dialer.data.DialerUiState
import org.avium.dialer.data.RecentsFilter
import org.avium.dialer.data.T9Matcher

class DialerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DialerRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(DialerUiState())
    val uiState: StateFlow<DialerUiState> = _uiState.asStateFlow()

    private val _snackbarMessageRes = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val snackbarMessageRes: SharedFlow<Int> = _snackbarMessageRes.asSharedFlow()

    private var refreshDebounceJob: Job? = null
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
        )
        registerObserversIfPermitted()
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            val isDefault = repository.isDefaultDialer()
            val hasPerms = repository.hasRequiredPermissions()
            _uiState.value = _uiState.value.copy(
                isDefaultDialer = isDefault,
                hasRequiredPermissions = hasPerms,
                isLoading = true,
            )
            registerObserversIfPermitted()

            val sims = repository.loadSimAccounts()
            val logs = repository.loadCallLogs(sims)
            val contacts = repository.loadContacts()
            val favorites = contacts.filter { it.isStarred }

            val cur = _uiState.value
            _uiState.value = cur.copy(
                simAccounts = sims,
                callLogs = logs,
                filteredCallLogs = filterLogs(logs, cur.recentsFilter, cur.searchQuery),
                contacts = contacts,
                filteredContacts = filterContacts(contacts, cur.searchQuery),
                favorites = favorites,
                filteredFavorites = filterContacts(favorites, cur.searchQuery),
                t9Matches = T9Matcher.match(cur.dialpadInput, contacts, logs),
                isLoading = false,
            )
        }
    }

    fun selectTab(tab: DialerTab) {
        _uiState.value = _uiState.value.copy(selectedTab = tab)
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
        if (repository.handleSecretCodeIfMatched(next)) {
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

    fun initiateCall(number: String, explicitAccount: PhoneAccountHandle? = null) {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) {
            // Redial last outgoing or recent number if dialpad input is empty.
            val lastNumber = _uiState.value.callLogs.firstOrNull { it.hasCallableNumber }?.number
            if (!lastNumber.isNullOrBlank()) {
                setDialpadInput(lastNumber)
            }
            return
        }

        val sims = _uiState.value.simAccounts
        val isEmergency = repository.isEmergencyNumber(trimmed)
        val resolvedAccount = explicitAccount ?: if (!isEmergency && sims.size > 1) {
            val defaultSim = repository.getDefaultOutgoingAccount()
            if (defaultSim == null) {
                _uiState.value = _uiState.value.copy(pendingSimCallNumber = trimmed)
                return
            }
            defaultSim
        } else {
            null
        }

        repository.placeCall(trimmed, resolvedAccount)
        _uiState.value = _uiState.value.copy(
            pendingSimCallNumber = null,
            isDialpadOpen = false,
            dialpadInput = "",
            t9Matches = emptyList(),
        )
    }

    fun confirmSimCall(handle: PhoneAccountHandle) {
        val number = _uiState.value.pendingSimCallNumber ?: return
        _uiState.value = _uiState.value.copy(pendingSimCallNumber = null)
        initiateCall(number, handle)
    }

    fun dismissSimPicker() {
        _uiState.value = _uiState.value.copy(pendingSimCallNumber = null)
    }

    fun callVoicemail() {
        val vm = repository.getVoicemailNumber()
        if (!vm.isNullOrBlank()) {
            _snackbarMessageRes.tryEmit(R.string.dialpad_voicemail_hint)
            repository.placeCall(vm)
            _uiState.value = _uiState.value.copy(isDialpadOpen = false)
        } else {
            _snackbarMessageRes.tryEmit(R.string.dialpad_no_voicemail)
        }
    }

    fun openCallDetail(entry: CallLogEntry) {
        _uiState.value = _uiState.value.copy(
            selectedCallDetail = entry,
            selectedCallIsBlocked = false,
        )
        if (!entry.hasCallableNumber) return
        viewModelScope.launch {
            val blocked = repository.isNumberBlocked(entry.number)
            if (_uiState.value.selectedCallDetail?.id == entry.id) {
                _uiState.value = _uiState.value.copy(selectedCallIsBlocked = blocked)
            }
        }
    }

    fun closeCallDetail() {
        _uiState.value = _uiState.value.copy(selectedCallDetail = null)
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
                _uiState.value = _uiState.value.copy(selectedCallIsBlocked = !currentlyBlocked)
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

    private fun filterLogs(
        logs: List<CallLogEntry>,
        filter: RecentsFilter,
        query: String,
    ): List<CallLogEntry> {
        val byType = when (filter) {
            RecentsFilter.ALL -> logs
            RecentsFilter.MISSED -> logs.filter {
                it.callType == CallLog.Calls.MISSED_TYPE || it.callType == CallLog.Calls.REJECTED_TYPE
            }
            RecentsFilter.OUTGOING -> logs.filter { it.callType == CallLog.Calls.OUTGOING_TYPE }
            RecentsFilter.INCOMING -> logs.filter { it.callType == CallLog.Calls.INCOMING_TYPE }
        }
        val q = query.trim()
        if (q.isEmpty()) return byType
        return byType.filter {
            it.displayTitle.contains(q, ignoreCase = true) ||
                it.number.contains(q, ignoreCase = true) ||
                it.formattedNumber.contains(q, ignoreCase = true) ||
                (it.geocodedLocation?.contains(q, ignoreCase = true) == true)
        }
    }

    private fun filterContacts(
        contacts: List<ContactItem>,
        query: String,
    ): List<ContactItem> {
        val q = query.trim()
        if (q.isEmpty()) return contacts
        return contacts.filter { c ->
            c.displayName.contains(q, ignoreCase = true) ||
                c.allNumbers.any { it.contains(q, ignoreCase = true) }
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
        val cr = getApplication<Application>().contentResolver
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
                getApplication<Application>().contentResolver.unregisterContentObserver(contentObserver)
            }
            callLogObserverRegistered = false
            contactsObserverRegistered = false
        }
    }
}
