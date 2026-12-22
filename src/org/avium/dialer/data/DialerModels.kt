package org.avium.dialer.data

import android.provider.CallLog
import android.telecom.PhoneAccountHandle
import org.avium.dialer.telecom.CallDisconnectError
import org.avium.dialer.telecom.CallRecordingItem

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
    BLOCKED,
}

enum class DateBucket {
    TODAY,
    YESTERDAY,
    EARLIER,
}

enum class PlaceCallResult {
    PLACED,
    HANDED_OFF_EMERGENCY,
    PERMISSION_REQUIRED,
    FAILED,
}

enum class CallerIdKind {
    NONE,
    USER_TAG,
    OFFICIAL,
    CARRIER,
    BANK,
    DELIVERY,
    GOV,
    EMERGENCY,
    SERVICE_ONLINE,
    SPAM_PROMO,
    SPAM_400,
    VIRTUAL_CARRIER,
    OVERSEAS_RISK,
    SPAM_ONLINE,
}

data class CallerIdInfo(
    val label: String,
    val kind: CallerIdKind,
    val isSpamOrRisk: Boolean = false,
    val isVerified: Boolean = false,
    val isUserTag: Boolean = false,
    val reportCount: Int = 0,
)

data class UserNumberTag(
    val label: String,
    val isSpam: Boolean = false,
)

data class CallHistoryRecord(
    val id: Long,
    val callType: Int,
    val dateMillis: Long,
    val durationSeconds: Long,
    val simLabel: String?,
    val geocodedLocation: String?,
    val simSlotIndex: Int? = null,
    val simAccentColor: Int? = null,
)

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
    val simSlotIndex: Int? = null,
    val simAccentColor: Int? = null,
    val rawGeocodedLocation: String? = null,
    val callerId: CallerIdInfo? = null,
    val groupCount: Int = 1,
    val groupedIds: List<Long> = listOf(id),
    val historyRecords: List<CallHistoryRecord> = listOf(
        CallHistoryRecord(
            id = id,
            callType = callType,
            dateMillis = dateMillis,
            durationSeconds = durationSeconds,
            simLabel = simLabel,
            geocodedLocation = geocodedLocation,
            simSlotIndex = simSlotIndex,
            simAccentColor = simAccentColor,
        ),
    ),
) {
    val hasCallableNumber: Boolean
        get() = numberPresentation == CallLog.Calls.PRESENTATION_ALLOWED && number.isNotBlank()

    val displayTitle: String
        get() = cachedName?.takeIf { it.isNotBlank() }
            ?: formattedNumber.takeIf { it.isNotBlank() }
            ?: number
}

data class ContactPhoneNumber(
    val number: String,
    val label: String = "",
)

data class ContactItem(
    val id: Long,
    val lookupKey: String,
    val lookupUri: String,
    val displayName: String,
    val primaryNumber: String,
    val formattedPrimaryNumber: String,
    val allNumbers: List<String>,
    val labeledNumbers: List<ContactPhoneNumber> = emptyList(),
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

data class BlockedNumberItem(
    val id: Long,
    val originalNumber: String,
    val formattedNumber: String,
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
    val selectedCallUserTag: UserNumberTag? = null,
    val simAccounts: List<SimAccountOption> = emptyList(),
    val pendingSimCallNumber: String? = null,
    val pendingSimCallIsVideo: Boolean = false,
    val pendingContactNumberPicker: ContactItem? = null,
    val isSettingsOpen: Boolean = false,
    val isBlockedManagerOpen: Boolean = false,
    val dialpadTonesEnabled: Boolean = true,
    val showDurationOnRecents: Boolean = false,
    val videoCrbtEnabled: Boolean = true,
    val autoRecordEnabled: Boolean = false,
    val blockedCallNotifyEnabled: Boolean = true,
    val whitelistContactsEnabled: Boolean = true,
    val blockSpamRulesEnabled: Boolean = false,
    val blockOverseasUnknownEnabled: Boolean = false,
    val blockVirtualCarrierEnabled: Boolean = false,
    val blockHiddenUnknownEnabled: Boolean = false,
    val onlineLookupEnabled: Boolean = true,
    val isHomeRegionCn: Boolean = false,
    val preCallError: CallDisconnectError? = null,
    val pendingForceCallNumber: String? = null,
    val pendingForceCallAccount: PhoneAccountHandle? = null,
    val pendingForceCallIsVideo: Boolean = false,
    val canManageBlockedNumbers: Boolean = false,
    val blockedNumbers: List<BlockedNumberItem> = emptyList(),
    val blockedPrefixes: List<String> = emptyList(),
    val quickReplies: List<String> = emptyList(),
    val callRecordings: List<CallRecordingItem> = emptyList(),
    val isDefaultDialer: Boolean = true,
    val hasRequiredPermissions: Boolean = true,
    val isLoading: Boolean = false,
)
