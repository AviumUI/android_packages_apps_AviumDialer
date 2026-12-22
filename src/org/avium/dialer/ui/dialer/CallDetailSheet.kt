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
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface
import org.avium.dialer.ui.components.SimSlotIcon
import org.avium.dialer.ui.components.md3eSegmentedShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallDetailSheet(
    entry: CallLogEntry,
    isBlocked: Boolean,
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
    var pendingDeleteRecord by remember(entry.id) { mutableStateOf<CallHistoryRecord?>(null) }
    val allRecords = entry.historyRecords
    val recentRecords = remember(allRecords) { allRecords.take(3) }
    val hasMoreRecords = allRecords.size > 3

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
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
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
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

                // Management Actions (MD3E Segmented List: Block / Delete)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val actionCount = if (entry.hasCallableNumber) 2 else 1
                    var actionIndex = 0
                    if (entry.hasCallableNumber) {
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
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.detail_delete_single_confirm_title)) },
            text = {
                Text(stringResource(R.string.detail_delete_single_confirm_message, typeText, dateText))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteRecord = null
                        onDeleteSingleRecord(toDelete.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.detail_delete_single_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRecord = null }) {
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
}

@OptIn(ExperimentalMaterial3Api::class)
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.detail_delete_single_confirm_title)) },
            text = {
                Text(stringResource(R.string.detail_delete_single_confirm_message, typeText, dateText))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteRecord = null
                        onDeleteSingleRecord(toDelete.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.detail_delete_single_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRecord = null }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}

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
        shape = md3eSegmentedShape(index = index, count = groupSize),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                        ?: when (record.simSlotIndex) {
                            1 -> Color(0xFF1A73E8)
                            2 -> Color(0xFF00897B)
                            else -> MaterialTheme.colorScheme.primary
                        }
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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
