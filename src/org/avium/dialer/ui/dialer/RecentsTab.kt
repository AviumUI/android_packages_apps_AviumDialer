package org.avium.dialer.ui.dialer

import android.provider.CallLog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.dialer.R
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.DateBucket
import org.avium.dialer.data.RecentsFilter
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar

@Composable
fun RecentsTab(
    callLogs: List<CallLogEntry>,
    activeFilter: RecentsFilter,
    onSelectFilter: (RecentsFilter) -> Unit,
    onCallClick: (String) -> Unit,
    onEntryClick: (CallLogEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val grouped = remember(callLogs) {
        val order = listOf(DateBucket.TODAY, DateBucket.YESTERDAY, DateBucket.EARLIER)
        val map = callLogs.groupBy { it.dateBucket }
        order.mapNotNull { bucket ->
            val items = map[bucket]
            if (items.isNullOrEmpty()) null else bucket to items
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Expressive Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val filters = listOf(
                RecentsFilter.ALL to R.string.filter_all,
                RecentsFilter.MISSED to R.string.filter_missed,
                RecentsFilter.OUTGOING to R.string.filter_outgoing,
                RecentsFilter.INCOMING to R.string.filter_incoming,
            )
            items(filters, key = { it.first.name }) { (filter, labelRes) ->
                val selected = activeFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { onSelectFilter(filter) },
                    label = {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        selectedBorderColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                )
            }
        }

        if (callLogs.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.empty_recents_title),
                subtitle = stringResource(R.string.empty_recents_subtitle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 48.dp),
            )
        } else {
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 112.dp + navBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                grouped.forEach { (bucket, entries) ->
                    item(key = "header_${bucket.name}") {
                        val headerRes = when (bucket) {
                            DateBucket.TODAY -> R.string.section_today
                            DateBucket.YESTERDAY -> R.string.section_yesterday
                            DateBucket.EARLIER -> R.string.section_earlier
                        }
                        Text(
                            text = stringResource(headerRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                    items(entries, key = { it.id }) { entry ->
                        CallLogCard(
                            entry = entry,
                            onClick = { onEntryClick(entry) },
                            onCallClick = { onCallClick(entry.number) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallLogCard(
    entry: CallLogEntry,
    onClick: () -> Unit,
    onCallClick: () -> Unit,
) {
    val context = LocalContext.current
    val isMissed = entry.callType == CallLog.Calls.MISSED_TYPE ||
        entry.callType == CallLog.Calls.REJECTED_TYPE
    val baseTitle = when {
        entry.numberPresentation == CallLog.Calls.PRESENTATION_RESTRICTED ->
            stringResource(R.string.private_number)
        entry.hasCallableNumber || !entry.cachedName.isNullOrBlank() -> entry.displayTitle
        else -> stringResource(R.string.unknown_caller)
    }
    val title = if (entry.groupCount > 1) "$baseTitle (${entry.groupCount})" else baseTitle

    val timeStr = remember(entry.dateMillis, entry.dateBucket) {
        CallFormatting.formatCallTimestamp(context, entry.dateMillis, entry.dateBucket)
    }
    val typeLabel = remember(entry.callType) {
        CallFormatting.callTypeLabel(context, entry.callType)
    }
    val durationStr = remember(entry.durationSeconds) {
        CallFormatting.formatDuration(context, entry.durationSeconds)
    }

    val subtitleParts = remember(typeLabel, timeStr, durationStr, entry.geocodedLocation, entry.simLabel) {
        buildList {
            add(typeLabel)
            if (timeStr.isNotEmpty()) add(timeStr)
            if (durationStr.isNotEmpty()) add(durationStr)
            if (!entry.geocodedLocation.isNullOrBlank()) add(entry.geocodedLocation)
            if (!entry.simLabel.isNullOrBlank()) add(entry.simLabel)
        }.joinToString(" · ")
    }

    val callIcon: ImageVector = when (entry.callType) {
        CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Rounded.CallMade
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> Icons.AutoMirrored.Rounded.CallMissed
        CallLog.Calls.BLOCKED_TYPE -> Icons.Rounded.Block
        CallLog.Calls.VOICEMAIL_TYPE -> Icons.Rounded.Voicemail
        else -> Icons.AutoMirrored.Rounded.CallReceived
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContactAvatar(
                name = baseTitle,
                photoUri = entry.photoUri,
                size = 44.dp,
                isMissed = isMissed,
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isMissed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = callIcon,
                        contentDescription = typeLabel,
                        tint = if (isMissed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = subtitleParts,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (entry.hasCallableNumber) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable(onClick = onCallClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Phone,
                        contentDescription = stringResource(R.string.dialpad_call),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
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
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
