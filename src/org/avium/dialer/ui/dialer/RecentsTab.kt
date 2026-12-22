package org.avium.dialer.ui.dialer

import android.provider.CallLog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.dialer.R
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.DateBucket
import org.avium.dialer.data.RecentsFilter
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressiveCallCircleButton
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface
import org.avium.dialer.ui.components.SimSlotIcon
import org.avium.dialer.ui.theme.AviumDialerColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecentsTab(
    callLogs: List<CallLogEntry>,
    activeFilter: RecentsFilter,
    isFiltered: Boolean,
    onSelectFilter: (RecentsFilter) -> Unit,
    onCallClick: (String) -> Unit,
    onMessageClick: (String) -> Unit = {},
    onEntryClick: (CallLogEntry) -> Unit,
    blockedCount: Int = 0,
    showDurationOnRecents: Boolean = false,
    hasMultipleSims: Boolean = false,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onOpenBlockedManager: () -> Unit = {},
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val haptic = LocalHapticFeedback.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPadding = when {
        screenWidthDp < 360 -> 12.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 16.dp
    }
    val grouped = remember(callLogs) {
        val order = listOf(DateBucket.TODAY, DateBucket.YESTERDAY, DateBucket.EARLIER)
        val map = callLogs.groupBy { it.dateBucket }
        order.mapNotNull { bucket ->
            val items = map[bucket]
            if (items.isNullOrEmpty()) null else bucket to items
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Official MD3E Connected Button Group Filter Bar
        val filters = listOf(
            RecentsFilter.ALL to R.string.filter_all,
            RecentsFilter.MISSED to R.string.filter_missed,
            RecentsFilter.OUTGOING to R.string.filter_outgoing,
            RecentsFilter.INCOMING to R.string.filter_incoming,
            RecentsFilter.BLOCKED to R.string.filter_blocked,
        )
        Row(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            filters.forEachIndexed { idx, (filter, labelRes) ->
                val selected = activeFilter == filter
                val toggleShapes = when (idx) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    filters.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                }
                FilledTonalToggleButton(
                    checked = selected,
                    onCheckedChange = {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectFilter(filter)
                        }
                    },
                    shapes = toggleShapes,
                    colors = ToggleButtonDefaults.filledTonalToggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.semantics { role = Role.RadioButton },
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = if (selected) {
                            MaterialTheme.typography.labelLargeEmphasized
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        if (activeFilter == RecentsFilter.BLOCKED) {
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenBlockedManager()
                },
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.blocked_recents_banner_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ) {
                        Text(
                            text = if (blockedCount > 0) {
                                stringResource(R.string.blocked_manage_button_count, blockedCount)
                            } else {
                                stringResource(R.string.blocked_manage_button)
                            },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        val pullRefreshState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullRefreshState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
        AnimatedContent(
            targetState = activeFilter,
            transitionSpec = {
                val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                (slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
                    initialOffsetX = { (it * 0.08f * direction).roundToInt() },
                ) + fadeIn(tween(180))) togetherWith (slideOutHorizontally(
                    animationSpec = tween(140),
                    targetOffsetX = { (-it * 0.06f * direction).roundToInt() },
                ) + fadeOut(tween(120)))
            },
            modifier = Modifier.fillMaxSize(),
            label = "recents_filter_transition",
        ) { _ ->
            if (isRefreshing && callLogs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    ContainedLoadingIndicator()
                }
            } else if (callLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    EmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = stringResource(
                            if (isFiltered) R.string.empty_recents_filtered_title else R.string.empty_recents_title,
                        ),
                        subtitle = stringResource(
                            if (isFiltered) R.string.empty_recents_filtered_subtitle else R.string.empty_recents_subtitle,
                        ),
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 48.dp),
                    )
                }
            } else {
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 4.dp,
                        bottom = 112.dp + navBottom,
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    grouped.forEachIndexed { groupIdx, (bucket, entries) ->
                        item(key = "header_${bucket.name}") {
                            val headerRes = when (bucket) {
                                DateBucket.TODAY -> R.string.section_today
                                DateBucket.YESTERDAY -> R.string.section_yesterday
                                DateBucket.EARLIER -> R.string.section_earlier
                            }
                            Text(
                                text = stringResource(headerRes),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(
                                    start = 12.dp,
                                    top = if (groupIdx == 0) 6.dp else 16.dp,
                                    bottom = 6.dp,
                                ),
                            )
                        }
                        itemsIndexed(entries, key = { _, entry -> entry.id }) { idx, entry ->
                            CallLogCard(
                                entry = entry,
                                index = idx,
                                groupSize = entries.size,
                                showDurationOnRecents = showDurationOnRecents,
                                hasMultipleSims = hasMultipleSims,
                                onClick = { onEntryClick(entry) },
                                onCallClick = { onCallClick(entry.number) },
                                onMessageClick = { onMessageClick(entry.number) },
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallLogCard(
    entry: CallLogEntry,
    index: Int,
    groupSize: Int,
    showDurationOnRecents: Boolean = false,
    hasMultipleSims: Boolean = false,
    onClick: () -> Unit,
    onCallClick: () -> Unit,
    onMessageClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isMissed = entry.callType == CallLog.Calls.MISSED_TYPE
    val isBlockedCall = entry.callType == CallLog.Calls.BLOCKED_TYPE
    val isAlertCall = isMissed || isBlockedCall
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

    val subtitleParts = remember(typeLabel, timeStr, durationStr, showDurationOnRecents, entry.geocodedLocation) {
        buildList {
            add(typeLabel)
            if (timeStr.isNotEmpty()) add(timeStr)
            if (showDurationOnRecents && durationStr.isNotEmpty()) add(durationStr)
            if (!entry.geocodedLocation.isNullOrBlank()) add(entry.geocodedLocation)
        }.joinToString(" · ")
    }

    val callIcon: ImageVector = when (entry.callType) {
        CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Rounded.CallMade
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> Icons.AutoMirrored.Rounded.CallMissed
        CallLog.Calls.BLOCKED_TYPE -> Icons.Rounded.Block
        CallLog.Calls.VOICEMAIL_TYPE -> Icons.Rounded.Voicemail
        else -> Icons.AutoMirrored.Rounded.CallReceived
    }

    val canSwipe = entry.hasCallableNumber && entry.number.isNotBlank()
    val currentCanSwipe by rememberUpdatedState(canSwipe)
    val currentOnCall by rememberUpdatedState(onCallClick)
    val currentOnMessage by rememberUpdatedState(onMessageClick)
    val cardShape = ListItemDefaults.segmentedShapes(index = index, count = groupSize).shape

    @Suppress("DEPRECATION")
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { targetValue ->
            when (targetValue) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    if (currentCanSwipe) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnCall()
                    }
                    false
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    if (currentCanSwipe) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnMessage()
                    }
                    false
                }
                SwipeToDismissBoxValue.Settled -> true
            }
        },
        positionalThreshold = { totalDistance -> totalDistance * 0.25f },
    )

    LaunchedEffect(dismissState.targetValue) {
        if (canSwipe && dismissState.targetValue != SwipeToDismissBoxValue.Settled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape),
        enableDismissFromStartToEnd = canSwipe,
        enableDismissFromEndToStart = canSwipe,
        gesturesEnabled = canSwipe,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isSwipingRight = direction == SwipeToDismissBoxValue.StartToEnd
            val isSwipingLeft = direction == SwipeToDismissBoxValue.EndToStart
            val bgColor = when {
                isSwipingRight -> AviumDialerColors.CallGreen
                isSwipingLeft -> MaterialTheme.colorScheme.primary
                else -> Color.Transparent
            }
            val fgColor = when {
                isSwipingRight -> Color.White
                isSwipingLeft -> MaterialTheme.colorScheme.onPrimary
                else -> Color.Transparent
            }
            val actionScale by animateFloatAsState(
                targetValue = if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) 1.08f else 0.94f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
                label = "recents_swipe_action_scale",
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isSwipingRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (isSwipingRight) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.graphicsLayer {
                            scaleX = actionScale
                            scaleY = actionScale
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = stringResource(R.string.recents_swipe_call),
                            tint = fgColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.recents_swipe_call),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (isSwipingLeft) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.graphicsLayer {
                            scaleX = actionScale
                            scaleY = actionScale
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.recents_swipe_sms),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Sms,
                            contentDescription = stringResource(R.string.recents_swipe_sms),
                            tint = fgColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        },
    ) {
    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
                isMissed = isAlertCall,
                isVerified = entry.callerId?.isVerified == true,
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (isAlertCall || entry.callerId?.isSpamOrRisk == true) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val cid = entry.callerId
                    if (cid != null && cid.label.isNotBlank()) {
                        val badgeBg = when {
                            cid.isSpamOrRisk -> MaterialTheme.colorScheme.errorContainer
                            cid.isVerified -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.tertiaryContainer
                        }
                        val badgeFg = when {
                            cid.isSpamOrRisk -> MaterialTheme.colorScheme.onErrorContainer
                            cid.isVerified -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onTertiaryContainer
                        }
                        val badgeIcon = when {
                            cid.isSpamOrRisk -> Icons.Rounded.Warning
                            cid.isVerified -> Icons.Rounded.VerifiedUser
                            else -> Icons.Rounded.Label
                        }
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = badgeBg,
                            contentColor = badgeFg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = badgeIcon,
                                    contentDescription = null,
                                    tint = badgeFg,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = cid.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (hasMultipleSims && (entry.simSlotIndex != null || !entry.simLabel.isNullOrBlank())) {
                        val slot = entry.simSlotIndex ?: 1
                        val simColor = entry.simAccentColor?.let { Color(it) }
                            ?: when (slot) {
                                1 -> Color(0xFF1A73E8)
                                2 -> Color(0xFF00897B)
                                else -> Color(0xFFE65100)
                            }
                        SimSlotIcon(
                            slotIndex = slot,
                            tint = simColor,
                            size = 16.dp,
                        )
                    }
                    Icon(
                        imageVector = callIcon,
                        contentDescription = typeLabel,
                        tint = if (isAlertCall) {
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
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }

            if (entry.hasCallableNumber) {
                Spacer(modifier = Modifier.width(8.dp))
                ExpressiveCallCircleButton(
                    onClick = onCallClick,
                    contentDescription = stringResource(R.string.dialpad_call),
                )
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
                    .size(64.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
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
                style = MaterialTheme.typography.headlineSmallEmphasized,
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
