package org.avium.dialer.ui.dialer

import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.CallLog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.dialer.R
import org.avium.dialer.data.BlockedNumberItem
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.ContactItem
import org.avium.dialer.data.DialerPreferences
import org.avium.dialer.telecom.CallRecordingItem
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DialerSettingsSheet(
    isDefaultDialer: Boolean,
    dialpadTonesEnabled: Boolean,
    showDurationOnRecents: Boolean = false,
    videoCrbtEnabled: Boolean = true,
    autoRecordEnabled: Boolean = false,
    whitelistContactsEnabled: Boolean = true,
    blockSpamRulesEnabled: Boolean = false,
    blockOverseasUnknownEnabled: Boolean = false,
    blockVirtualCarrierEnabled: Boolean = false,
    blockHiddenUnknownEnabled: Boolean = false,
    onlineLookupEnabled: Boolean = true,
    isHomeRegionCn: Boolean = false,
    canManageBlockedNumbers: Boolean,
    blockedNumbers: List<BlockedNumberItem>,
    blockedPrefixes: List<String> = emptyList(),
    quickReplies: List<String>,
    callRecordings: List<CallRecordingItem> = emptyList(),
    onDeleteRecording: (Uri) -> Unit = {},
    onDismiss: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onOpenCallingAccounts: () -> Unit,
    onOpenBlockedManager: () -> Unit = {},
    onOpenSystemBlockedNumbers: () -> Unit,
    onSetDialpadTones: (Boolean) -> Unit,
    onSetShowDurationOnRecents: (Boolean) -> Unit = {},
    onSetVideoCrbtEnabled: (Boolean) -> Unit = {},
    onSetAutoRecordEnabled: (Boolean) -> Unit = {},
    onSetWhitelistContacts: (Boolean) -> Unit = {},
    onSetBlockSpamRules: (Boolean) -> Unit = {},
    onSetBlockOverseasUnknown: (Boolean) -> Unit = {},
    onSetBlockVirtualCarrier: (Boolean) -> Unit = {},
    onSetBlockHiddenUnknown: (Boolean) -> Unit = {},
    onSetOnlineLookup: (Boolean) -> Unit = {},
    onAddBlockedNumber: (String) -> Unit,
    onRemoveBlockedNumber: (String) -> Unit,
    onAddQuickReply: (String) -> Unit = {},
    onUpdateQuickReply: (Int, String) -> Unit,
    onRemoveQuickReply: (Int) -> Unit = {},
    onResetQuickReplies: () -> Unit = {},
    onClearCallHistory: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showQuickRepliesSheet by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showRecordingsSheet by remember { mutableStateOf(false) }
    var showSpamProtectionSheet by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp),
            )

            SettingsCategoryHeader(stringResource(R.string.settings_section_calling_protection))

            // Calling & Protection group (MD3E Segmented List; Default App hidden when already default)
            val activeSpamRuleCount = listOf(
                blockSpamRulesEnabled,
                blockOverseasUnknownEnabled,
                blockVirtualCarrierEnabled,
                blockHiddenUnknownEnabled,
            ).count { it }
            val callingCount = if (isDefaultDialer) 4 else 5
            var callingIdx = 0
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!isDefaultDialer) {
                    SettingsNavRow(
                        index = callingIdx++,
                        groupSize = callingCount,
                        icon = Icons.Rounded.Phone,
                        title = stringResource(R.string.settings_default_app_label),
                        subtitle = stringResource(R.string.settings_default_app_inactive),
                        iconTint = MaterialTheme.colorScheme.error,
                        showChevron = true,
                        onClick = onRequestDefaultDialer,
                    )
                }
                SettingsNavRow(
                    index = callingIdx++,
                    groupSize = callingCount,
                    icon = Icons.Rounded.SimCard,
                    title = stringResource(R.string.settings_calling_accounts),
                    subtitle = stringResource(R.string.settings_calling_accounts_desc),
                    onClick = {
                        onDismiss()
                        onOpenCallingAccounts()
                    },
                )
                SettingsNavRow(
                    index = callingIdx++,
                    groupSize = callingCount,
                    icon = Icons.Rounded.Block,
                    title = stringResource(R.string.settings_blocked_numbers),
                    subtitle = when {
                        canManageBlockedNumbers && blockedNumbers.isNotEmpty() && blockedPrefixes.isNotEmpty() ->
                            stringResource(
                                R.string.settings_blocked_rules_count,
                                blockedNumbers.size,
                                blockedPrefixes.size,
                            )
                        canManageBlockedNumbers && blockedNumbers.isNotEmpty() ->
                            stringResource(R.string.settings_blocked_numbers_count, blockedNumbers.size)
                        canManageBlockedNumbers && blockedPrefixes.isNotEmpty() ->
                            stringResource(R.string.blocked_tab_prefixes, blockedPrefixes.size)
                        else -> stringResource(R.string.settings_blocked_numbers_desc)
                    },
                    onClick = {
                        if (canManageBlockedNumbers) {
                            onDismiss()
                            onOpenBlockedManager()
                        } else {
                            onOpenSystemBlockedNumbers()
                        }
                    },
                )
                SettingsNavRow(
                    index = callingIdx++,
                    groupSize = callingCount,
                    icon = Icons.Rounded.Shield,
                    title = stringResource(R.string.settings_spam_protection_title),
                    subtitle = if (activeSpamRuleCount > 0) {
                        stringResource(R.string.settings_spam_protection_desc_active, activeSpamRuleCount)
                    } else {
                        stringResource(R.string.settings_spam_protection_desc_off)
                    },
                    onClick = { showSpamProtectionSheet = true },
                )
                SettingsSwitchRow(
                    index = callingIdx,
                    groupSize = callingCount,
                    icon = Icons.Rounded.Language,
                    title = stringResource(R.string.settings_online_lookup_title),
                    subtitle = stringResource(R.string.settings_online_lookup_desc),
                    checked = onlineLookupEnabled,
                    onCheckedChange = onSetOnlineLookup,
                )
            }

            SettingsCategoryHeader(stringResource(R.string.settings_section_calls_audio))

            // Sound, Video CRBT, Quick Replies & Call Recordings (MD3E Segmented List)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SettingsSwitchRow(
                    index = 0,
                    groupSize = 6,
                    icon = Icons.Rounded.VolumeUp,
                    title = stringResource(R.string.settings_dialpad_tones),
                    subtitle = stringResource(R.string.settings_dialpad_tones_desc),
                    checked = dialpadTonesEnabled,
                    onCheckedChange = onSetDialpadTones,
                )
                SettingsSwitchRow(
                    index = 1,
                    groupSize = 6,
                    icon = Icons.Rounded.History,
                    title = stringResource(R.string.settings_show_duration_on_recents),
                    subtitle = stringResource(R.string.settings_show_duration_on_recents_desc),
                    checked = showDurationOnRecents,
                    onCheckedChange = onSetShowDurationOnRecents,
                )
                SettingsSwitchRow(
                    index = 2,
                    groupSize = 6,
                    icon = Icons.Rounded.Videocam,
                    title = stringResource(R.string.settings_video_crbt),
                    subtitle = stringResource(R.string.settings_video_crbt_desc),
                    checked = videoCrbtEnabled,
                    onCheckedChange = onSetVideoCrbtEnabled,
                )
                SettingsSwitchRow(
                    index = 3,
                    groupSize = 6,
                    icon = Icons.Rounded.FiberManualRecord,
                    title = stringResource(R.string.settings_auto_record),
                    subtitle = stringResource(R.string.settings_auto_record_desc),
                    checked = autoRecordEnabled,
                    onCheckedChange = onSetAutoRecordEnabled,
                )
                SettingsNavRow(
                    index = 4,
                    groupSize = 6,
                    icon = Icons.Rounded.Message,
                    title = stringResource(R.string.settings_quick_responses),
                    subtitle = stringResource(R.string.settings_quick_responses_desc),
                    onClick = { showQuickRepliesSheet = true },
                )
                SettingsNavRow(
                    index = 5,
                    groupSize = 6,
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.settings_call_recordings),
                    subtitle = stringResource(R.string.settings_call_recordings_desc, callRecordings.size),
                    onClick = { showRecordingsSheet = true },
                )
            }

            SettingsCategoryHeader(stringResource(R.string.settings_section_history))

            // History management group
            SettingsNavRow(
                index = 0,
                groupSize = 1,
                icon = Icons.Rounded.DeleteSweep,
                title = stringResource(R.string.settings_clear_history),
                subtitle = stringResource(R.string.settings_clear_history_desc),
                iconTint = MaterialTheme.colorScheme.error,
                titleColor = MaterialTheme.colorScheme.error,
                showChevron = false,
                onClick = { showClearHistoryConfirm = true },
            )
        }
    }

    if (showSpamProtectionSheet) {
        SpamProtectionSheet(
            whitelistContactsEnabled = whitelistContactsEnabled,
            blockSpamRulesEnabled = blockSpamRulesEnabled,
            blockOverseasUnknownEnabled = blockOverseasUnknownEnabled,
            blockVirtualCarrierEnabled = blockVirtualCarrierEnabled,
            blockHiddenUnknownEnabled = blockHiddenUnknownEnabled,
            isHomeRegionCn = isHomeRegionCn,
            onSetWhitelistContacts = onSetWhitelistContacts,
            onSetBlockSpamRules = onSetBlockSpamRules,
            onSetBlockOverseasUnknown = onSetBlockOverseasUnknown,
            onSetBlockVirtualCarrier = onSetBlockVirtualCarrier,
            onSetBlockHiddenUnknown = onSetBlockHiddenUnknown,
            onDismiss = { showSpamProtectionSheet = false },
        )
    }

    if (showRecordingsSheet) {
        CallRecordingsSheet(
            recordings = callRecordings,
            onDelete = onDeleteRecording,
            onDismiss = { showRecordingsSheet = false },
        )
    }

    if (showQuickRepliesSheet) {
        QuickRepliesSheet(
            quickReplies = quickReplies,
            onAdd = onAddQuickReply,
            onUpdate = onUpdateQuickReply,
            onRemove = onRemoveQuickReply,
            onReset = onResetQuickReplies,
            onDismiss = { showQuickRepliesSheet = false },
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.settings_clear_history_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_history_confirm_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearHistoryConfirm = false
                        onClearCallHistory()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.settings_clear_history_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearHistoryConfirm = false }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}

private val CN_SPAM_PREFIX_PRESETS = listOf("952", "954", "400", "950", "951", "0215")
private val GLOBAL_SPAM_PREFIX_PRESETS = listOf("800", "888", "877", "866", "0800", "0900")

private fun normalizeBlockedCompareKey(number: String): String {
    val digits = number.filter { it.isDigit() }
    return when {
        digits.length > 11 -> digits.takeLast(11)
        digits.isNotEmpty() -> digits
        else -> number.trim()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlockedNumbersSheet(
    canManageBlockedNumbers: Boolean,
    blockedCallNotifyEnabled: Boolean,
    whitelistContactsEnabled: Boolean = true,
    blockSpamRulesEnabled: Boolean = false,
    blockOverseasUnknownEnabled: Boolean = false,
    blockVirtualCarrierEnabled: Boolean = false,
    blockHiddenUnknownEnabled: Boolean = false,
    isHomeRegionCn: Boolean = false,
    blockedNumbers: List<BlockedNumberItem>,
    blockedPrefixes: List<String> = emptyList(),
    allCallLogs: List<CallLogEntry>,
    contacts: List<ContactItem>,
    onSetBlockedCallNotify: (Boolean) -> Unit,
    onSetWhitelistContacts: (Boolean) -> Unit = {},
    onSetBlockSpamRules: (Boolean) -> Unit = {},
    onSetBlockOverseasUnknown: (Boolean) -> Unit = {},
    onSetBlockVirtualCarrier: (Boolean) -> Unit = {},
    onSetBlockHiddenUnknown: (Boolean) -> Unit = {},
    onAddBlockedNumber: (String) -> Unit,
    onRemoveBlockedNumber: (String) -> Unit,
    onAddBlockedPrefix: (String) -> Unit = {},
    onRemoveBlockedPrefix: (String) -> Unit = {},
    onOpenSystemBlockedNumbers: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = imeVisible
    }
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPadding = when {
        screenWidthDp < 360 -> 14.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 18.dp
    }

    var inputNumber by remember { mutableStateOf("") }
    var inputPrefix by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showRecentPicker by remember { mutableStateOf(false) }
    var showSpamRulesSheet by remember { mutableStateOf(false) }
    val blockedPrefixSet = remember(blockedPrefixes) { blockedPrefixes.toHashSet() }
    val prefixPresets = remember(isHomeRegionCn) { if (isHomeRegionCn) CN_SPAM_PREFIX_PRESETS else GLOBAL_SPAM_PREFIX_PRESETS }

    val contactNameByKey = remember(contacts) {
        val map = HashMap<String, String>(contacts.size * 2)
        for (c in contacts) {
            for (n in c.allNumbers) {
                val key = normalizeBlockedCompareKey(n)
                if (key.isNotEmpty()) {
                    map.putIfAbsent(key, c.displayName)
                }
            }
        }
        map
    }

    val blockedKeyToOriginal = remember(blockedNumbers) {
        val map = HashMap<String, String>(blockedNumbers.size * 2)
        for (item in blockedNumbers) {
            val key = normalizeBlockedCompareKey(item.originalNumber)
            if (key.isNotEmpty()) {
                map.putIfAbsent(key, item.originalNumber)
            }
        }
        map
    }

    val filteredBlockedNumbers = remember(blockedNumbers, searchQuery, contactNameByKey) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            blockedNumbers
        } else {
            blockedNumbers.filter { item ->
                val contactName = contactNameByKey[normalizeBlockedCompareKey(item.originalNumber)]
                item.formattedNumber.contains(q, ignoreCase = true) ||
                    item.originalNumber.contains(q, ignoreCase = true) ||
                    (contactName?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    val blockedCallLogs = remember(allCallLogs) {
        allCallLogs.filter { it.callType == CallLog.Calls.BLOCKED_TYPE }
    }

    val recentBlockableCandidates = remember(allCallLogs, blockedKeyToOriginal) {
        val seen = HashSet<String>()
        val list = ArrayList<CallLogEntry>()
        for (entry in allCallLogs) {
            if (!entry.hasCallableNumber) continue
            val key = normalizeBlockedCompareKey(entry.number)
            if (key.isEmpty() || key in blockedKeyToOriginal || !seen.add(key)) continue
            list.add(entry)
            if (list.size >= 30) break
        }
        list
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = horizontalPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header with Title, Count Badge & Close Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_blocked_manager_title),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = (blockedNumbers.size + blockedPrefixes.size).toString(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = onDismiss,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.post_dial_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Notification toggle + Smart Anti-Spam Protection entry
                val activeSpamCount = listOf(
                    blockSpamRulesEnabled,
                    blockOverseasUnknownEnabled,
                    blockVirtualCarrierEnabled,
                    blockHiddenUnknownEnabled,
                ).count { it }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SettingsSwitchRow(
                        index = 0,
                        groupSize = 2,
                        icon = Icons.Rounded.NotificationsActive,
                        title = stringResource(R.string.settings_blocked_notify_title),
                        subtitle = stringResource(R.string.settings_blocked_notify_desc),
                        checked = blockedCallNotifyEnabled,
                        onCheckedChange = onSetBlockedCallNotify,
                    )
                    SettingsNavRow(
                        index = 1,
                        groupSize = 2,
                        icon = Icons.Rounded.Shield,
                        title = stringResource(R.string.settings_spam_protection_title),
                        subtitle = if (activeSpamCount > 0) {
                            stringResource(R.string.settings_spam_protection_desc_active, activeSpamCount)
                        } else {
                            stringResource(R.string.settings_spam_protection_desc_off)
                        },
                        onClick = { showSpamRulesSheet = true },
                    )
                }

                if (!canManageBlockedNumbers) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_block_requires_default),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenSystemBlockedNumbers()
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_blocked_open_system),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    // Official MD3E Connected ToggleButton Group (Numbers / Spam Prefixes / Logs)
                    val tabs = listOf(
                        stringResource(R.string.blocked_tab_numbers, blockedNumbers.size),
                        stringResource(R.string.blocked_tab_prefixes, blockedPrefixes.size),
                        stringResource(R.string.blocked_tab_logs, blockedCallLogs.size),
                    )
                    val tabTextStyle = if (screenWidthDp < 400) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.labelLarge
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tabs.forEachIndexed { idx, tabLabel ->
                            val isSelected = selectedTab == idx
                            val tabShapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                tabs.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            }
                            FilledTonalToggleButton(
                                checked = isSelected,
                                onCheckedChange = {
                                    if (!isSelected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedTab = idx
                                    }
                                },
                                shapes = tabShapes,
                                colors = ToggleButtonDefaults.filledTonalToggleButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceBright,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { role = Role.RadioButton },
                            ) {
                                Text(
                                    text = tabLabel,
                                    style = tabTextStyle.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (selectedTab == 0) {
                        // Quick-Add Exact Number + Pick From Recents
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = inputNumber,
                                onValueChange = {
                                    inputNumber = it.filter { ch -> ch.isDigit() || ch in setOf('+', '-', ' ') }.take(24)
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.settings_blocked_add_hint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(18.dp),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (inputNumber.isNotBlank()) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onAddBlockedNumber(inputNumber)
                                            inputNumber = ""
                                        }
                                        focusManager.clearFocus(force = true)
                                    },
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    if (inputNumber.isNotBlank()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onAddBlockedNumber(inputNumber)
                                        inputNumber = ""
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                                enabled = inputNumber.isNotBlank(),
                                modifier = Modifier.height(52.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_blocked_add_action),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start,
                        ) {
                            ExpressivePressSurface(
                                onClick = { showRecentPicker = true },
                                shape = RoundedCornerShape(99.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                pressedScale = 0.94f,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.blocked_pick_from_recents),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    } else if (selectedTab == 1) {
                        // Custom Prefix Input (min 3 digits) + Common Spam Presets
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = inputPrefix,
                                onValueChange = {
                                    inputPrefix = DialerPreferences.normalizePrefix(it)
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.blocked_prefix_add_hint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(18.dp),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (inputPrefix.length >= DialerPreferences.MIN_BLOCKED_PREFIX_LENGTH) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onAddBlockedPrefix(inputPrefix)
                                            inputPrefix = ""
                                        }
                                        focusManager.clearFocus(force = true)
                                    },
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    if (inputPrefix.length >= DialerPreferences.MIN_BLOCKED_PREFIX_LENGTH) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onAddBlockedPrefix(inputPrefix)
                                        inputPrefix = ""
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                                enabled = inputPrefix.length >= DialerPreferences.MIN_BLOCKED_PREFIX_LENGTH,
                                modifier = Modifier.height(52.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.blocked_prefix_add_action),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.blocked_prefix_presets_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )

                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(prefixPresets, key = { it }) { preset ->
                                val isActive = preset in blockedPrefixSet
                                ExpressivePressSurface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (isActive) {
                                            onRemoveBlockedPrefix(preset)
                                        } else {
                                            onAddBlockedPrefix(preset)
                                        }
                                    },
                                    shape = RoundedCornerShape(99.dp),
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceBright
                                    },
                                    contentColor = if (isActive) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    pressedScale = 0.93f,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = if (isActive) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "$preset*",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Search Bar when 4+ blocked numbers
                    if (selectedTab == 0 && blockedNumbers.size >= 4) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceBright,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.blocked_search_hint),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = { focusManager.clearFocus(force = true) },
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        shapes = IconButtonDefaults.shapes(),
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.clear_search),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Scrollable Tab Content
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (selectedTab == 0) {
                            if (filteredBlockedNumbers.isEmpty()) {
                                item(key = "blocked_empty") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceBright,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_blocked_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp, vertical = 24.dp),
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    filteredBlockedNumbers,
                                    key = { _, item -> "num_${item.id}_${item.originalNumber}" },
                                ) { idx, item ->
                                    val matchedName = contactNameByKey[normalizeBlockedCompareKey(item.originalNumber)]
                                    Surface(
                                        shape = ListItemDefaults.segmentedShapes(index = idx, count = filteredBlockedNumbers.size).shape,
                                        color = MaterialTheme.colorScheme.surfaceBright,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 72.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.errorContainer),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Block,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = matchedName ?: item.formattedNumber,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!matchedName.isNullOrBlank()) {
                                                    Text(
                                                        text = item.formattedNumber,
                                                        style = MaterialTheme.typography.bodySmall.copy(
                                                            fontFeatureSettings = "tnum",
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            ExpressivePressSurface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onRemoveBlockedNumber(item.originalNumber)
                                                },
                                                shape = RoundedCornerShape(99.dp),
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                                pressedScale = 0.92f,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.blocked_remove_action),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (selectedTab == 1) {
                            if (blockedPrefixes.isEmpty()) {
                                item(key = "blocked_prefixes_empty") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceBright,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.blocked_prefixes_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp, vertical = 24.dp),
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    blockedPrefixes,
                                    key = { _, prefix -> "prefix_$prefix" },
                                ) { idx, prefix ->
                                    Surface(
                                        shape = ListItemDefaults.segmentedShapes(index = idx, count = blockedPrefixes.size).shape,
                                        color = MaterialTheme.colorScheme.surfaceBright,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 72.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.errorContainer),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Block,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "$prefix*",
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = stringResource(R.string.blocked_prefix_rule_desc, prefix),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            ExpressivePressSurface(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onRemoveBlockedPrefix(prefix)
                                                },
                                                shape = RoundedCornerShape(99.dp),
                                                color = MaterialTheme.colorScheme.errorContainer,
                                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                                pressedScale = 0.92f,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.blocked_remove_action),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (blockedCallLogs.isEmpty()) {
                                item(key = "blocked_logs_empty") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceBright,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.blocked_logs_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp, vertical = 24.dp),
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    blockedCallLogs,
                                    key = { _, entry -> "log_${entry.id}" },
                                ) { idx, entry ->
                                    val key = normalizeBlockedCompareKey(entry.number)
                                    val blockedOriginal = blockedKeyToOriginal[key]
                                    val fullDate = remember(entry.dateMillis) {
                                        CallFormatting.formatFullDateTime(context, entry.dateMillis)
                                    }
                                    val displayTitle = when {
                                        entry.hasCallableNumber || !entry.cachedName.isNullOrBlank() -> entry.displayTitle
                                        else -> stringResource(R.string.unknown_caller)
                                    }
                                    Surface(
                                        shape = ListItemDefaults.segmentedShapes(index = idx, count = blockedCallLogs.size).shape,
                                        color = MaterialTheme.colorScheme.surfaceBright,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 72.dp)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.errorContainer),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Block,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = displayTitle,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = fullDate,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (blockedOriginal != null) {
                                                ExpressivePressSurface(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onRemoveBlockedNumber(blockedOriginal)
                                                    },
                                                    shape = RoundedCornerShape(99.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    pressedScale = 0.92f,
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.detail_unblock_number),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpamRulesSheet) {
        SpamProtectionSheet(
            whitelistContactsEnabled = whitelistContactsEnabled,
            blockSpamRulesEnabled = blockSpamRulesEnabled,
            blockOverseasUnknownEnabled = blockOverseasUnknownEnabled,
            blockVirtualCarrierEnabled = blockVirtualCarrierEnabled,
            blockHiddenUnknownEnabled = blockHiddenUnknownEnabled,
            isHomeRegionCn = isHomeRegionCn,
            onSetWhitelistContacts = onSetWhitelistContacts,
            onSetBlockSpamRules = onSetBlockSpamRules,
            onSetBlockOverseasUnknown = onSetBlockOverseasUnknown,
            onSetBlockVirtualCarrier = onSetBlockVirtualCarrier,
            onSetBlockHiddenUnknown = onSetBlockHiddenUnknown,
            onDismiss = { showSpamRulesSheet = false },
        )
    }

    if (showRecentPicker) {
        AlertDialog(
            onDismissRequest = { showRecentPicker = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.blocked_pick_from_recents)) },
            text = {
                if (recentBlockableCandidates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.blocked_pick_recents_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        recentBlockableCandidates.forEachIndexed { idx, entry ->
                            ExpressiveSegmentedItemSurface(
                                index = idx,
                                count = recentBlockableCandidates.size,
                                outerRadius = 20.dp,
                                innerRadius = 4.dp,
                                onClick = {
                                    onAddBlockedNumber(entry.number)
                                    showRecentPicker = false
                                },
                                containerColor = MaterialTheme.colorScheme.surfaceBright,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.displayTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (entry.formattedNumber.isNotBlank() && entry.formattedNumber != entry.displayTitle) {
                                            Text(
                                                text = entry.formattedNumber,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showRecentPicker = false }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SpamProtectionSheet(
    whitelistContactsEnabled: Boolean,
    blockSpamRulesEnabled: Boolean,
    blockOverseasUnknownEnabled: Boolean,
    blockVirtualCarrierEnabled: Boolean,
    blockHiddenUnknownEnabled: Boolean,
    isHomeRegionCn: Boolean,
    onSetWhitelistContacts: (Boolean) -> Unit,
    onSetBlockSpamRules: (Boolean) -> Unit,
    onSetBlockOverseasUnknown: (Boolean) -> Unit,
    onSetBlockVirtualCarrier: (Boolean) -> Unit,
    onSetBlockHiddenUnknown: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_spam_protection_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.post_dial_cancel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            val totalRows = if (isHomeRegionCn) 5 else 4
            var rowIdx = 0
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SettingsSwitchRow(
                    index = rowIdx++,
                    groupSize = totalRows,
                    icon = Icons.Rounded.Contacts,
                    title = stringResource(R.string.spam_whitelist_contacts_title),
                    subtitle = stringResource(R.string.spam_whitelist_contacts_desc),
                    checked = whitelistContactsEnabled,
                    onCheckedChange = onSetWhitelistContacts,
                )
                SettingsSwitchRow(
                    index = rowIdx++,
                    groupSize = totalRows,
                    icon = Icons.Rounded.Shield,
                    title = stringResource(R.string.spam_block_rules_title),
                    subtitle = stringResource(R.string.spam_block_rules_desc),
                    checked = blockSpamRulesEnabled,
                    onCheckedChange = onSetBlockSpamRules,
                )
                SettingsSwitchRow(
                    index = rowIdx++,
                    groupSize = totalRows,
                    icon = Icons.Rounded.Language,
                    title = stringResource(R.string.spam_block_overseas_title),
                    subtitle = stringResource(R.string.spam_block_overseas_desc),
                    checked = blockOverseasUnknownEnabled,
                    onCheckedChange = onSetBlockOverseasUnknown,
                )
                if (isHomeRegionCn) {
                    SettingsSwitchRow(
                        index = rowIdx++,
                        groupSize = totalRows,
                        icon = Icons.Rounded.SimCard,
                        title = stringResource(R.string.spam_block_virtual_title),
                        subtitle = stringResource(R.string.spam_block_virtual_desc),
                        checked = blockVirtualCarrierEnabled,
                        onCheckedChange = onSetBlockVirtualCarrier,
                    )
                }
                SettingsSwitchRow(
                    index = rowIdx,
                    groupSize = totalRows,
                    icon = Icons.Rounded.VisibilityOff,
                    title = stringResource(R.string.spam_block_hidden_title),
                    subtitle = stringResource(R.string.spam_block_hidden_desc),
                    checked = blockHiddenUnknownEnabled,
                    onCheckedChange = onSetBlockHiddenUnknown,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsCategoryHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    index: Int,
    groupSize: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        onClick = { onCheckedChange(!checked) },
        containerColor = MaterialTheme.colorScheme.surfaceBright,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(it)
                },
                thumbContent = {
                    Icon(
                        imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = null,
                        tint = if (checked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        }
    }
}

@Composable
private fun SettingsNavRow(
    index: Int,
    groupSize: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    showChevron: Boolean = true,
    onClick: () -> Unit,
) {
    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.surfaceBright,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}


private fun formatRecordingTitle(displayName: String, fallbackTitle: String): String {
    val base = displayName.substringBeforeLast('.')
    val match = Regex("^Call_(.+)_(\\d{8}_\\d{6})$").matchEntire(base)
    val peer = match?.groupValues?.getOrNull(1)?.replace('_', ' ')?.trim()
    if (!peer.isNullOrBlank()) {
        return if (peer.equals("Call", ignoreCase = true)) fallbackTitle else peer
    }
    return base.removePrefix("Call_").replace('_', ' ').trim().ifBlank { fallbackTitle }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallRecordingsSheet(
    recordings: List<CallRecordingItem>,
    onDelete: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPadding = when {
        screenWidthDp < 360 -> 14.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 18.dp
    }

    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val fallbackRecordingTitle = stringResource(R.string.settings_call_recordings)
    var activeId by remember { mutableStateOf<Long?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isPrepared by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var focusRequest by remember { mutableStateOf<AudioFocusRequest?>(null) }
    var pendingDelete by remember { mutableStateOf<CallRecordingItem?>(null) }

    fun abandonAudioFocus() {
        focusRequest?.let { req ->
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }

    fun requestAudioFocus(): Boolean {
        abandonAudioFocus()
        val am = audioManager ?: return true
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                ) {
                    runCatching { player?.pause() }
                    isPlaying = false
                    if (change == AudioManager.AUDIOFOCUS_LOSS) {
                        abandonAudioFocus()
                    }
                }
            }
            .build()
        val res = runCatching { am.requestAudioFocus(req) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            focusRequest = req
            return true
        }
        return false
    }

    fun releasePlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        abandonAudioFocus()
        player = null
        activeId = null
        isPlaying = false
        isPrepared = false
        currentPosMs = 0L
        totalDurationMs = 0L
    }

    fun applySpeed(mp: MediaPlayer, speed: Float) {
        runCatching {
            mp.playbackParams = mp.playbackParams.setSpeed(speed)
        }
    }

    fun startOrToggleRecording(item: CallRecordingItem) {
        val currentMp = player
        if (activeId == item.id && currentMp != null) {
            if (!isPrepared) return
            if (isPlaying) {
                runCatching { currentMp.pause() }
                abandonAudioFocus()
                isPlaying = false
            } else {
                requestAudioFocus()
                runCatching {
                    applySpeed(currentMp, playbackSpeed)
                    currentMp.start()
                    isPlaying = true
                }
            }
            return
        }

        releasePlayer()
        val mp = MediaPlayer()
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val preparing = runCatching {
            mp.setAudioAttributes(audioAttrs)
            mp.setDataSource(context, item.uri)
            mp.setOnPreparedListener { readyMp ->
                if (player !== readyMp) {
                    runCatching { readyMp.release() }
                    return@setOnPreparedListener
                }
                isPrepared = true
                val preparedDuration = readyMp.duration.toLong().coerceAtLeast(item.durationMillis)
                totalDurationMs = preparedDuration
                currentPosMs = 0L
                requestAudioFocus()
                applySpeed(readyMp, playbackSpeed)
                runCatching {
                    readyMp.start()
                    isPlaying = true
                }
            }
            mp.setOnCompletionListener {
                isPlaying = false
                currentPosMs = totalDurationMs
                abandonAudioFocus()
            }
            mp.setOnErrorListener { _, _, _ ->
                releasePlayer()
                true
            }
            player = mp
            activeId = item.id
            isPrepared = false
            totalDurationMs = item.durationMillis
            currentPosMs = 0L
            mp.prepareAsync()
            true
        }.getOrDefault(false)
        if (!preparing) {
            releasePlayer()
            runCatching { mp.release() }
        }
    }

    fun cyclePlaybackSpeed() {
        val next = when {
            playbackSpeed < 1.25f -> 1.5f
            playbackSpeed < 1.75f -> 2f
            else -> 1f
        }
        playbackSpeed = next
        player?.let { mp ->
            if (isPrepared && isPlaying) {
                applySpeed(mp, next)
            }
        }
    }

    LaunchedEffect(activeId, isPlaying, isPrepared) {
        while (activeId != null && isPlaying && isPrepared) {
            val mp = player ?: break
            runCatching {
                currentPosMs = mp.currentPosition.toLong().coerceAtLeast(0L)
                val dur = mp.duration.toLong()
                if (dur > 0L) totalDurationMs = dur
            }
            delay(200L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = {
            releasePlayer()
            onDismiss()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = horizontalPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_call_recordings),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = recordings.size.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            releasePlayer()
                            onDismiss()
                        },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.post_dial_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (recordings.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(MaterialShapes.Cookie9Sided.toShape())
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.recordings_empty),
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.recordings_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(recordings, key = { _, item -> item.id }) { idx, item ->
                            val isActive = activeId == item.id
                            val isItemPlaying = isActive && isPlaying
                            val itemDurationMs = if (isActive && totalDurationMs > 0L) {
                                totalDurationMs
                            } else {
                                item.durationMillis
                            }
                            val durStr = if (itemDurationMs > 0L) {
                                CallFormatting.formatChronometer(itemDurationMs)
                            } else {
                                ""
                            }
                            val dateStr = remember(item.dateAddedMillis) {
                                CallFormatting.formatFullDateTime(context, item.dateAddedMillis)
                            }

                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    startOrToggleRecording(item)
                                },
                                shape = ListItemDefaults.segmentedShapes(index = idx, count = recordings.size).shape,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceBright
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isActive) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = if (isItemPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = stringResource(
                                                    if (isItemPlaying) R.string.recordings_pause else R.string.recordings_play,
                                                ),
                                                tint = if (isActive) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                },
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = formatRecordingTitle(item.displayName, fallbackRecordingTitle),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(modifier = Modifier.height(1.dp))
                                            Text(
                                                text = if (durStr.isNotEmpty()) "$durStr · $dateStr" else dateStr,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "audio/mp4"
                                                    putExtra(Intent.EXTRA_STREAM, item.uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                runCatching {
                                                    context.startActivity(
                                                        Intent.createChooser(
                                                            shareIntent,
                                                            context.getString(R.string.recordings_share),
                                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                    )
                                                }
                                            },
                                            shapes = IconButtonDefaults.shapes(),
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Share,
                                                contentDescription = stringResource(R.string.recordings_share),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }

                                        IconButton(
                                            onClick = { pendingDelete = item },
                                            shapes = IconButtonDefaults.shapes(),
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = stringResource(R.string.recordings_delete_action),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }

                                    // Expanded Interactive MD3E Audio Player
                                    AnimatedVisibility(
                                        visible = isActive,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut(),
                                    ) {
                                        val safeTotal = itemDurationMs.coerceAtLeast(1L)
                                        val sliderPos = (currentPosMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
                                        val speedText = when {
                                            playbackSpeed < 1.25f -> "1"
                                            playbackSpeed < 1.75f -> "1.5"
                                            else -> "2"
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp),
                                        ) {
                                            LinearWavyProgressIndicator(
                                                progress = { sliderPos },
                                                amplitude = { if (isItemPlaying) 1f else 0f },
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                            )
                                            Slider(
                                                value = sliderPos,
                                                onValueChange = { fraction ->
                                                    val seekMs = (fraction * safeTotal).toLong().coerceIn(0L, safeTotal)
                                                    currentPosMs = seekMs
                                                    if (isPrepared) {
                                                        runCatching { player?.seekTo(seekMs.toInt()) }
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = "${CallFormatting.formatChronometer(currentPosMs)} / ${CallFormatting.formatChronometer(itemDurationMs)}",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Surface(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        cyclePlaybackSpeed()
                                                    },
                                                    shape = RoundedCornerShape(99.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.recordings_speed_label, speedText),
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontFeatureSettings = "tnum",
                                                        ),
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val targetDelete = pendingDelete
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.recordings_delete_confirm_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.recordings_delete_confirm_message,
                        formatRecordingTitle(targetDelete.displayName, fallbackRecordingTitle),
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (activeId == targetDelete.id) releasePlayer()
                        onDelete(targetDelete.uri)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.recordings_delete_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickRepliesSheet(
    quickReplies: List<String>,
    onAdd: (String) -> Unit,
    onUpdate: (Int, String) -> Unit,
    onRemove: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = imeVisible
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPadding = when {
        screenWidthDp < 360 -> 14.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 18.dp
    }

    var newReplyDraft by remember { mutableStateOf("") }
    var editingIndex by remember { mutableIntStateOf(-1) }
    val canAddMore = quickReplies.size < DialerPreferences.MAX_QUICK_REPLIES

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = horizontalPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header with Title, Reset & Close
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_quick_responses),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReset()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.quick_replies_reset),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.post_dial_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Quick-Add Input Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newReplyDraft,
                        onValueChange = { newReplyDraft = it.take(120) },
                        enabled = canAddMore,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.quick_replies_add_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (canAddMore && newReplyDraft.isNotBlank()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onAdd(newReplyDraft)
                                    newReplyDraft = ""
                                }
                                focusManager.clearFocus(force = true)
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (canAddMore && newReplyDraft.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAdd(newReplyDraft)
                                newReplyDraft = ""
                                focusManager.clearFocus(force = true)
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                        enabled = canAddMore && newReplyDraft.isNotBlank(),
                        modifier = Modifier.height(52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.quick_replies_add_action),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = stringResource(
                            R.string.quick_replies_count_limit,
                            quickReplies.size,
                            DialerPreferences.MAX_QUICK_REPLIES,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Segmented List of Quick Replies
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(quickReplies, key = { idx, msg -> "${idx}_$msg" }) { idx, msg ->
                        ExpressiveSegmentedItemSurface(
                            index = idx,
                            count = quickReplies.size,
                            onClick = { editingIndex = idx },
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 72.dp)
                                    .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                if (quickReplies.size > 1) {
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onRemove(idx)
                                        },
                                        shapes = IconButtonDefaults.shapes(),
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.quick_replies_remove),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingIndex in quickReplies.indices) {
        var draft by remember(editingIndex) { mutableStateOf(quickReplies[editingIndex]) }
        AlertDialog(
            onDismissRequest = { editingIndex = -1 },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.settings_quick_response_edit_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(120) },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onUpdate(editingIndex, draft)
                        }
                        editingIndex = -1
                    },
                    enabled = draft.isNotBlank(),
                ) {
                    Text(stringResource(R.string.settings_save))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingIndex = -1 }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}
