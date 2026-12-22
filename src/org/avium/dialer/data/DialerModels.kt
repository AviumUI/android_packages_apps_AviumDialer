package org.avium.dialer.data

import android.provider.CallLog
import android.telecom.PhoneAccountHandle

enum class DialerTab {
    FAVORITES,
    RECENTS,
    CONTACTS,
}

enum class RecentsFilter {
    ALL,
    MISSED,
    OUTGOING,
    INCOMING,
}

enum class DateBucket {
    TODAY,
    YESTERDAY,
    EARLIER,
}

data class CallLogEntry(
    val id: Long,
    val number: String,
    val formattedNumber: String,
    val cachedName: String?,
    val photoUri: String?,
    val lookupUri: String?,
    val callType: Int,
    val dateMillis: Long,
    val durationSeconds: Long,
    val geocodedLocation: String?,
    val simLabel: String?,
    val numberPresentation: Int,
    val dateBucket: DateBucket,
    val groupCount: Int = 1,
    val groupedIds: List<Long> = listOf(id),
) {
    val hasCallableNumber: Boolean
        get() = numberPresentation == CallLog.Calls.PRESENTATION_ALLOWED && number.isNotBlank()

    val displayTitle: String
        get() = cachedName?.takeIf { it.isNotBlank() }
            ?: formattedNumber.takeIf { it.isNotBlank() }
            ?: number
}

data class ContactItem(
    val id: Long,
    val lookupKey: String,
    val lookupUri: String,
    val displayName: String,
    val primaryNumber: String,
    val formattedPrimaryNumber: String,
    val allNumbers: List<String>,
    val photoUri: String?,
    val isStarred: Boolean,
    val sortLetter: String,
)

data class T9Match(
    val id: String,
    val displayName: String,
    val number: String,
    val formattedNumber: String,
    val photoUri: String?,
    val matchedNumberRange: IntRange? = null,
    val isFromContacts: Boolean = true,
)

data class SimAccountOption(
    val handle: PhoneAccountHandle,
    val label: String,
    val slotIndex: Int,
    val accentColor: Int? = null,
)

data class DialerUiState(
    val selectedTab: DialerTab = DialerTab.RECENTS,
    val searchQuery: String = "",
    val recentsFilter: RecentsFilter = RecentsFilter.ALL,
    val callLogs: List<CallLogEntry> = emptyList(),
    val filteredCallLogs: List<CallLogEntry> = emptyList(),
    val favorites: List<ContactItem> = emptyList(),
    val filteredFavorites: List<ContactItem> = emptyList(),
    val contacts: List<ContactItem> = emptyList(),
    val filteredContacts: List<ContactItem> = emptyList(),
    val dialpadInput: String = "",
    val isDialpadOpen: Boolean = false,
    val t9Matches: List<T9Match> = emptyList(),
    val selectedCallDetail: CallLogEntry? = null,
    val selectedCallIsBlocked: Boolean = false,
    val simAccounts: List<SimAccountOption> = emptyList(),
    val pendingSimCallNumber: String? = null,
    val isDefaultDialer: Boolean = true,
    val hasRequiredPermissions: Boolean = true,
    val isLoading: Boolean = false,
)
