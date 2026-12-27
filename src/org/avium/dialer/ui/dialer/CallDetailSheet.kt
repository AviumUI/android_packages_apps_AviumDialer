package org.avium.dialer.ui.dialer

import android.provider.CallLog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.avium.dialer.R
import org.avium.dialer.data.CallHistoryRecord
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.UserNumberTag
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface
import org.avium.dialer.ui.components.SimSlotIcon
import org.avium.dialer.ui.theme.simSlotAccent

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CallDetailSheet(
    entry: CallLogEntry,
    isBlocked: Boolean,
    currentUserTag: UserNumberTag? = null,
    onSaveNumberTag: (label: String, isSpam: Boolean, alsoBlock: Boolean) -> Unit = { _, _, _ -> },
    onClearNumberTag: () -> Unit = {},
    onDismiss: () -> Unit,
    onCall: (String) -> Unit,
    onVideoCall: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onAddOrViewContact: (CallLogEntry) -> Unit,
    onCopyNumber: (String) -> Unit,
    onToggleBlock: () -> Unit,
    onDeleteEntry: () -> Unit,
    onDeleteSingleRecord: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPadding = when {
        screenWidthDp < 360 -> 14.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 16.dp
    }
    val isMissed = entry.callType == CallLog.Calls.MISSED_TYPE
    val title = when {
        entry.numberPresentation == CallLog.Calls.PRESENTATION_RESTRICTED ->
            stringResource(R.string.private_number)
        entry.hasCallableNumber || !entry.cachedName.isNullOrBlank() -> entry.displayTitle
        else -> stringResource(R.string.unknown_caller)
    }

    var showAllHistory by remember(entry.id) { mutableStateOf(false) }
    var showTagSheet by remember(entry.id) { mutableStateOf(false) }
    var pendingDeleteRecord by remember(entry.id) { mutableStateOf<CallHistoryRecord?>(null) }
    val allRecords = entry.historyRecords
    val recentRecords = remember(allRecords) { allRecords.take(3) }
    val hasMoreRecords = allRecords.size > 3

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
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = horizontalPadding)
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ContactAvatar(
                    name = title,
                    photoUri = entry.photoUri,
                    size = 68.dp,
                    isMissed = isMissed,
                    isVerified = entry.callerId?.isVerified == true,
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (entry.hasCallableNumber && entry.formattedNumber.isNotBlank() && entry.formattedNumber != title) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.formattedNumber,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!entry.geocodedLocation.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.geocodedLocation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val detailCid = entry.callerId
                if (detailCid != null && detailCid.label.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val pillBg = when {
                        detailCid.isSpamOrRisk -> MaterialTheme.colorScheme.errorContainer
                        detailCid.isVerified -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.tertiaryContainer
                    }
                    val pillFg = when {
                        detailCid.isSpamOrRisk -> MaterialTheme.colorScheme.onErrorContainer
                        detailCid.isVerified -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    val pillIcon = when {
                        detailCid.isSpamOrRisk -> Icons.Rounded.Warning
                        detailCid.isVerified -> Icons.Rounded.VerifiedUser
                        else -> Icons.Rounded.Label
                    }
                    Surface(
                        onClick = { if (entry.hasCallableNumber) showTagSheet = true },
                        shape = RoundedCornerShape(99.dp),
                        color = pillBg,
                        contentColor = pillFg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = pillIcon,
                                contentDescription = null,
                                tint = pillFg,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = detailCid.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Quick Action Row (responsive equal-weight columns; circles never squish into ovals)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val rawCircle = when {
                        maxWidth < 360.dp -> 46.dp
                        maxWidth < 400.dp -> 48.dp
                        else -> 52.dp
                    }
                    val maxSafeCircle = ((maxWidth - 16.dp) / 5f).coerceAtLeast(36.dp)
                    val circleSize = rawCircle.coerceAtMost(maxSafeCircle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        DetailQuickAction(
                            icon = Icons.Rounded.Phone,
                            label = stringResource(R.string.detail_call),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            enabled = entry.hasCallableNumber,
                            circleSize = circleSize,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onCall(entry.number)
                            },
                        )
                        DetailQuickAction(
                            icon = Icons.Rounded.Videocam,
                            label = stringResource(R.string.incall_video_call),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            enabled = entry.hasCallableNumber,
                            circleSize = circleSize,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onVideoCall(entry.number)
                            },
                        )
                        DetailQuickAction(
                            icon = Icons.Rounded.Message,
                            label = stringResource(R.string.detail_message),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            enabled = entry.hasCallableNumber,
                            circleSize = circleSize,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onMessage(entry.number)
                            },
                        )
                        DetailQuickAction(
                            icon = if (entry.lookupUri != null) Icons.Rounded.Person else Icons.Rounded.PersonAdd,
                            label = stringResource(
                                if (entry.lookupUri != null) R.string.detail_view_contact else R.string.detail_add_contact,
                            ),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            enabled = entry.hasCallableNumber || entry.lookupUri != null,
                            circleSize = circleSize,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onAddOrViewContact(entry)
                            },
                        )
                        DetailQuickAction(
                            icon = Icons.Rounded.ContentCopy,
                            label = stringResource(R.string.detail_copy_number),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            enabled = entry.hasCallableNumber,
                            circleSize = circleSize,
                            modifier = Modifier.weight(1f),
                            onClick = { onCopyNumber(entry.number) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Recent Call History (MD3E Segmented List showing latest 3 + "More" for all records)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.detail_recent_calls_title),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (allRecords.size > 1) {
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.detail_calls_count_badge, allRecords.size),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val segmentedCount = recentRecords.size + if (hasMoreRecords) 1 else 0
                    recentRecords.forEachIndexed { idx, record ->
                        CallHistoryRecordRow(
                            record = record,
                            index = idx,
                            groupSize = segmentedCount,
                            onDeleteClick = { pendingDeleteRecord = record },
                        )
                    }
                    if (hasMoreRecords) {
                        ExpressiveSegmentedItemSurface(
                            index = recentRecords.size,
                            count = segmentedCount,
                            onClick = { showAllHistory = true },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.detail_more_calls, allRecords.size),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Management Actions (MD3E Segmented List: Tag / Block / Delete)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val actionCount = if (entry.hasCallableNumber) 3 else 1
                    var actionIndex = 0
                    if (entry.hasCallableNumber) {
                        SheetActionListRow(
                            index = actionIndex++,
                            groupSize = actionCount,
                            icon = Icons.Rounded.Label,
                            label = stringResource(
                                if (currentUserTag != null) R.string.detail_edit_tag_number else R.string.detail_tag_number,
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = { showTagSheet = true },
                        )
                        SheetActionListRow(
                            index = actionIndex++,
                            groupSize = actionCount,
                            icon = Icons.Rounded.Block,
                            label = stringResource(
                                if (isBlocked) R.string.detail_unblock_number else R.string.detail_block_number,
                            ),
                            tint = MaterialTheme.colorScheme.error,
                            onClick = onToggleBlock,
                        )
                    }
                    SheetActionListRow(
                        index = actionIndex,
                        groupSize = actionCount,
                        icon = Icons.Rounded.Delete,
                        label = if (entry.groupCount > 1) {
                            stringResource(R.string.detail_delete_all_entries, entry.groupCount)
                        } else {
                            stringResource(R.string.detail_delete_entry)
                        },
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = onDeleteEntry,
                    )
                }
            }
        }
    }

    val toDelete = pendingDeleteRecord
    if (toDelete != null) {
        val typeText = CallFormatting.callTypeLabel(context, toDelete.callType)
        val dateText = CallFormatting.formatFullDateTime(context, toDelete.dateMillis)
        AlertDialog(
            onDismissRequest = { pendingDeleteRecord = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.detail_delete_single_confirm_title)) },
            text = {
                Text(stringResource(R.string.detail_delete_single_confirm_message, typeText, dateText))
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteRecord = null
                        onDeleteSingleRecord(toDelete.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.detail_delete_single_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDeleteRecord = null }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }

    if (showAllHistory) {
        AllCallHistorySheet(
            title = title,
            subtitle = entry.formattedNumber.takeIf { entry.hasCallableNumber && it.isNotBlank() && it != title },
            records = allRecords,
            horizontalPadding = horizontalPadding,
            onDeleteSingleRecord = onDeleteSingleRecord,
            onDismiss = { showAllHistory = false },
        )
    }

    if (showTagSheet && entry.hasCallableNumber) {
        NumberTagSheet(
            formattedNumber = entry.formattedNumber.ifBlank { entry.number },
            currentTag = currentUserTag,
            isAlreadyBlocked = isBlocked,
            onSave = { label, isSpam, alsoBlock ->
                showTagSheet = false
                onSaveNumberTag(label, isSpam, alsoBlock)
            },
            onClear = {
                showTagSheet = false
                onClearNumberTag()
            },
            onDismiss = { showTagSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NumberTagSheet(
    formattedNumber: String,
    currentTag: UserNumberTag?,
    isAlreadyBlocked: Boolean,
    onSave: (label: String, isSpam: Boolean, alsoBlock: Boolean) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(
        Triple(R.string.tag_preset_spam, stringResource(R.string.tag_preset_spam), true),
        Triple(R.string.tag_preset_fraud, stringResource(R.string.tag_preset_fraud), true),
        Triple(R.string.tag_preset_agency, stringResource(R.string.tag_preset_agency), true),
        Triple(R.string.tag_preset_delivery, stringResource(R.string.tag_preset_delivery), false),
        Triple(R.string.tag_preset_finance, stringResource(R.string.tag_preset_finance), true),
        Triple(R.string.tag_preset_custom, stringResource(R.string.tag_preset_custom), false),
    )
    val initialPresetIdx = remember(currentTag, presets) {
        if (currentTag == null) {
            0
        } else {
            val found = presets.indexOfFirst { it.second == currentTag.label && it.first != R.string.tag_preset_custom }
            if (found >= 0) found else presets.lastIndex
        }
    }
    var selectedIdx by remember(currentTag) { mutableStateOf(initialPresetIdx) }
    var customText by remember(currentTag) {
        mutableStateOf(
            if (currentTag != null && initialPresetIdx == presets.lastIndex) currentTag.label else "",
        )
    }
    var alsoBlock by remember { mutableStateOf(false) }

    val isCustomSelected = selectedIdx == presets.lastIndex
    val resolvedLabel = if (isCustomSelected) customText.trim() else presets[selectedIdx].second
    val resolvedIsSpam = if (isCustomSelected) alsoBlock else presets[selectedIdx].third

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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.tag_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formattedNumber,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.tag_sheet_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 2-column balanced MD3E preset chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.chunked(2).forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            val idx = rowIdx * 2 + colIdx
                            val selected = selectedIdx == idx
                            val isRiskChip = item.third
                            val bg = when {
                                selected && isRiskChip -> MaterialTheme.colorScheme.errorContainer
                                selected -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceBright
                            }
                            val fg = when {
                                selected && isRiskChip -> MaterialTheme.colorScheme.onErrorContainer
                                selected -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Surface(
                                onClick = { selectedIdx = idx },
                                shape = RoundedCornerShape(16.dp),
                                color = bg,
                                contentColor = fg,
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = fg,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        text = item.second,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isCustomSelected) {
                OutlinedTextField(
                    value = customText,
                    onValueChange = { customText = it.take(24) },
                    placeholder = { Text(stringResource(R.string.tag_custom_input_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!isAlreadyBlocked) {
                Surface(
                    onClick = { alsoBlock = !alsoBlock },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = alsoBlock,
                            onCheckedChange = { alsoBlock = it },
                        )
                        Text(
                            text = stringResource(R.string.tag_also_block_checkbox),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentTag != null) {
                    TextButton(onClick = onClear) {
                        Text(
                            text = stringResource(R.string.tag_clear_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
                OutlinedButton(onClick = onDismiss) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
                Button(
                    onClick = { onSave(resolvedLabel, resolvedIsSpam, alsoBlock) },
                    shapes = ButtonDefaults.shapes(),
                    enabled = resolvedLabel.isNotBlank(),
                ) {
                    Text(stringResource(R.string.settings_save))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AllCallHistorySheet(
    title: String,
    subtitle: String?,
    records: List<CallHistoryRecord>,
    horizontalPadding: Dp,
    onDeleteSingleRecord: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var pendingDeleteRecord by remember { mutableStateOf<CallHistoryRecord?>(null) }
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
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = horizontalPadding),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.detail_all_calls_title, records.size),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subline = if (!subtitle.isNullOrBlank()) "$title · $subtitle" else title
                        Text(
                            text = subline,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(records, key = { _, rec -> rec.id }) { idx, record ->
                        CallHistoryRecordRow(
                            record = record,
                            index = idx,
                            groupSize = records.size,
                            onDeleteClick = { pendingDeleteRecord = record },
                        )
                    }
                }
            }
        }
    }

    val toDelete = pendingDeleteRecord
    if (toDelete != null) {
        val typeText = CallFormatting.callTypeLabel(context, toDelete.callType)
        val dateText = CallFormatting.formatFullDateTime(context, toDelete.dateMillis)
        AlertDialog(
            onDismissRequest = { pendingDeleteRecord = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.detail_delete_single_confirm_title)) },
            text = {
                Text(stringResource(R.string.detail_delete_single_confirm_message, typeText, dateText))
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteRecord = null
                        onDeleteSingleRecord(toDelete.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.detail_delete_single_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDeleteRecord = null }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallHistoryRecordRow(
    record: CallHistoryRecord,
    index: Int,
    groupSize: Int,
    onDeleteClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val isMissed = record.callType == CallLog.Calls.MISSED_TYPE
    val fullDate = remember(record.dateMillis) {
        CallFormatting.formatFullDateTime(context, record.dateMillis)
    }
    val typeLabel = remember(record.callType) {
        CallFormatting.callTypeLabel(context, record.callType)
    }
    val durationStr = remember(record.durationSeconds) {
        CallFormatting.formatDuration(context, record.durationSeconds)
    }
    val callIcon: ImageVector = when (record.callType) {
        CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Rounded.CallMade
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> Icons.AutoMirrored.Rounded.CallMissed
        CallLog.Calls.BLOCKED_TYPE -> Icons.Rounded.Block
        CallLog.Calls.VOICEMAIL_TYPE -> Icons.Rounded.Voicemail
        else -> Icons.AutoMirrored.Rounded.CallReceived
    }

    val durationDisplay = if (durationStr.isNotEmpty()) {
        durationStr
    } else {
        stringResource(R.string.detail_call_not_connected)
    }

    Surface(
        shape = ListItemDefaults.segmentedShapes(index = index, count = groupSize).shape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isMissed) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = callIcon,
                    contentDescription = typeLabel,
                    tint = if (isMissed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = typeLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isMissed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(1.dp))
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

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = durationDisplay,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isMissed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (record.simSlotIndex != null || !record.simLabel.isNullOrBlank()) {
                    val simColor = record.simAccentColor?.let { Color(it) }
                        ?: MaterialTheme.colorScheme.simSlotAccent(record.simSlotIndex)
                    Spacer(modifier = Modifier.height(3.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = simColor.copy(alpha = 0.15f),
                        contentColor = simColor,
                        modifier = Modifier.widthIn(max = 136.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            if (record.simSlotIndex != null) {
                                SimSlotIcon(
                                    slotIndex = record.simSlotIndex,
                                    tint = simColor,
                                    size = 14.dp,
                                )
                            }
                            if (!record.simLabel.isNullOrBlank()) {
                                Text(
                                    text = record.simLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (onDeleteClick != null) {
                IconButton(
                    onClick = onDeleteClick,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.detail_delete_single_action),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailQuickAction(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    circleSize: Dp = 48.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        ExpressivePressSurface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
            contentColor = contentColor,
            pressedScale = 0.88f,
            modifier = Modifier
                .size(circleSize)
                .aspectRatio(1f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(if (circleSize < 48.dp) 20.dp else 22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SheetActionListRow(
    index: Int,
    groupSize: Int,
    icon: ImageVector,
    label: String,
    tint: Color,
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
