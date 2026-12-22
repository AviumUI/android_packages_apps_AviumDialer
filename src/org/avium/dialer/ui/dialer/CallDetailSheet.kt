package org.avium.dialer.ui.dialer

import android.provider.CallLog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.dialer.R
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallDetailSheet(
    entry: CallLogEntry,
    isBlocked: Boolean,
    onDismiss: () -> Unit,
    onCall: (String) -> Unit,
    onMessage: (String) -> Unit,
    onAddOrViewContact: (CallLogEntry) -> Unit,
    onCopyNumber: (String) -> Unit,
    onToggleBlock: () -> Unit,
    onDeleteEntry: () -> Unit,
) {
    val context = LocalContext.current
    val isMissed = entry.callType == CallLog.Calls.MISSED_TYPE ||
        entry.callType == CallLog.Calls.REJECTED_TYPE
    val title = when {
        entry.numberPresentation == CallLog.Calls.PRESENTATION_RESTRICTED ->
            stringResource(R.string.private_number)
        entry.hasCallableNumber || !entry.cachedName.isNullOrBlank() -> entry.displayTitle
        else -> stringResource(R.string.unknown_caller)
    }
    val fullDate = remember(entry.dateMillis) {
        CallFormatting.formatFullDateTime(context, entry.dateMillis)
    }
    val typeLabel = remember(entry.callType) {
        CallFormatting.callTypeLabel(context, entry.callType)
    }
    val durationStr = remember(entry.durationSeconds) {
        CallFormatting.formatDuration(context, entry.durationSeconds)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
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
                )
            }

            if (!entry.geocodedLocation.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.geocodedLocation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Quick Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                DetailQuickAction(
                    icon = Icons.Rounded.Phone,
                    label = stringResource(R.string.detail_call),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    enabled = entry.hasCallableNumber,
                    onClick = {
                        onDismiss()
                        onCall(entry.number)
                    },
                )
                DetailQuickAction(
                    icon = Icons.Rounded.Message,
                    label = stringResource(R.string.detail_message),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    enabled = entry.hasCallableNumber,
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
                    onClick = { onCopyNumber(entry.number) },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Metadata Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetadataRow(
                        label = stringResource(R.string.detail_date_label),
                        value = "$typeLabel · $fullDate",
                    )
                    if (durationStr.isNotEmpty()) {
                        MetadataRow(
                            label = stringResource(R.string.detail_duration_label),
                            value = durationStr,
                        )
                    }
                    if (!entry.simLabel.isNullOrBlank()) {
                        MetadataRow(
                            label = stringResource(R.string.detail_sim_label),
                            value = entry.simLabel,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Management Actions (Block / Delete)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (entry.hasCallableNumber) {
                        SheetActionListRow(
                            icon = Icons.Rounded.Block,
                            label = stringResource(
                                if (isBlocked) R.string.detail_unblock_number else R.string.detail_block_number,
                            ),
                            tint = MaterialTheme.colorScheme.error,
                            onClick = onToggleBlock,
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )
                    }
                    SheetActionListRow(
                        icon = Icons.Rounded.Delete,
                        label = stringResource(R.string.detail_delete_entry),
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = onDeleteEntry,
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
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(74.dp),
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = "tnum",
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SheetActionListRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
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
            )
        }
    }
}
