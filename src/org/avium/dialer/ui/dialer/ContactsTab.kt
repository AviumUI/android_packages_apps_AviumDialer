package org.avium.dialer.ui.dialer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.avium.dialer.R
import org.avium.dialer.data.ContactItem
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressiveCallCircleButton
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface

private val ALPHABET_INDEX = listOf(
    "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
    "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "#",
)

private fun findSectionItemIndex(letter: String, sectionIndexMap: Map<String, Int>): Int? {
    sectionIndexMap[letter]?.let { return it }
    val pos = ALPHABET_INDEX.indexOf(letter)
    if (pos < 0) return sectionIndexMap.values.firstOrNull()
    for (i in (pos - 1) downTo 0) {
        sectionIndexMap[ALPHABET_INDEX[i]]?.let { return it }
    }
    for (i in (pos + 1) until ALPHABET_INDEX.size) {
        sectionIndexMap[ALPHABET_INDEX[i]]?.let { return it }
    }
    return sectionIndexMap.values.firstOrNull()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContactsTab(
    contacts: List<ContactItem>,
    onCallClick: (ContactItem) -> Unit,
    onContactClick: (ContactItem) -> Unit,
    onToggleFavorite: (ContactItem) -> Unit,
    onAddContactClick: () -> Unit,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val grouped = remember(contacts) {
        contacts.groupBy { it.sortLetter }.entries.toList()
    }
    val sectionIndexMap = remember(grouped) {
        val map = LinkedHashMap<String, Int>(grouped.size)
        var runningIndex = 1 // 0 is create_contact_action
        for ((letter, list) in grouped) {
            map[letter.uppercase()] = runningIndex
            runningIndex += 1 + list.size
        }
        map
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val isNarrow = screenWidthDp < 360
    val horizontalPadding = when {
        isNarrow -> 12.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 16.dp
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val showAlphabetScroller = contacts.isNotEmpty()
    val listEndPadding = if (showAlphabetScroller) {
        horizontalPadding + if (isNarrow) 20.dp else 22.dp
    } else {
        horizontalPadding
    }

    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    var railHeightPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var activeDragLetter by remember { mutableStateOf<String?>(null) }
    var bubbleLetter by remember { mutableStateOf("A") }
    var touchYPx by remember { mutableFloatStateOf(0f) }

    val currentSectionMap by rememberUpdatedState(sectionIndexMap)
    val visibleSectionLetter by remember(sectionIndexMap) {
        derivedStateOf {
            val firstIdx = listState.firstVisibleItemIndex
            var current: String? = null
            for ((letter, idx) in sectionIndexMap) {
                if (idx <= firstIdx) {
                    current = letter
                } else {
                    break
                }
            }
            current ?: sectionIndexMap.keys.firstOrNull()
        }
    }
    val highlightedLetter = activeDragLetter ?: visibleSectionLetter

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = listEndPadding,
                top = 8.dp,
                bottom = 112.dp + navBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "create_contact_action") {
                ExpressivePressSurface(
                    onClick = onAddContactClick,
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    pressedScale = 0.975f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.detail_add_contact),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (isLoading && contacts.isEmpty()) {
                item(key = "loading_contacts") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 72.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ContainedLoadingIndicator()
                    }
                }
            } else if (contacts.isEmpty()) {
                item(key = "empty_contacts") {
                    EmptyStateCard(
                        icon = Icons.Rounded.People,
                        title = stringResource(R.string.empty_contacts_title),
                        subtitle = stringResource(R.string.empty_contacts_subtitle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 36.dp),
                    )
                }
            } else {
                grouped.forEachIndexed { groupIdx, (letter, list) ->
                    item(key = "section_$letter") {
                        Text(
                            text = letter,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(
                                start = 12.dp,
                                top = if (groupIdx == 0) 6.dp else 16.dp,
                                bottom = 6.dp,
                            ),
                        )
                    }
                    itemsIndexed(list, key = { _, contact -> contact.id }) { idx, contact ->
                        ContactRowCard(
                            contact = contact,
                            index = idx,
                            groupSize = list.size,
                            onRowClick = { onContactClick(contact) },
                            onToggleFavorite = { onToggleFavorite(contact) },
                            onCallClick = { onCallClick(contact) },
                        )
                    }
                }
            }
        }

        if (showAlphabetScroller) {
            val bubbleSizeDp = 56.dp
            val bubbleSizePx = remember(density) { with(density) { bubbleSizeDp.toPx() } }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(
                        top = 10.dp,
                        bottom = 106.dp + navBottom,
                        end = 4.dp,
                    )
                    .heightIn(max = 468.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
                    },
                    tonalElevation = if (isDragging) 3.dp else 0.dp,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(24.dp)
                        .fillMaxHeight()
                        .systemGestureExclusion()
                        .onSizeChanged { railHeightPx = it.height.toFloat() }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                isDragging = true
                                var lastLetter: String? = null

                                fun applyTouch(y: Float) {
                                    val h = railHeightPx
                                    if (h <= 0f) return
                                    val clampedY = y.coerceIn(0f, h)
                                    touchYPx = clampedY
                                    val idx = ((clampedY / h) * ALPHABET_INDEX.size)
                                        .toInt()
                                        .coerceIn(0, ALPHABET_INDEX.lastIndex)
                                    val letter = ALPHABET_INDEX[idx]
                                    if (letter != lastLetter) {
                                        lastLetter = letter
                                        activeDragLetter = letter
                                        bubbleLetter = letter
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val targetIdx = findSectionItemIndex(letter, currentSectionMap)
                                        if (targetIdx != null) {
                                            coroutineScope.launch {
                                                listState.scrollToItem(targetIdx)
                                            }
                                        }
                                    }
                                }

                                applyTouch(down.position.y)
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) {
                                            break
                                        }
                                        change.consume()
                                        applyTouch(change.position.y)
                                    }
                                } finally {
                                    isDragging = false
                                    activeDragLetter = null
                                }
                            }
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ALPHABET_INDEX.forEach { letter ->
                            val isActive = highlightedLetter == letter
                            val hasSection = sectionIndexMap.containsKey(letter)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isActive) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                                Text(
                                    text = letter,
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    color = when {
                                        isActive -> MaterialTheme.colorScheme.onPrimary
                                        hasSection -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                                    },
                                )
                            }
                        }
                    }
                }

                // Floating MD3E letter bubble tracking finger Y position
                androidx.compose.animation.AnimatedVisibility(
                    visible = isDragging,
                    enter = fadeIn() + scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
                    ),
                    exit = fadeOut() + scaleOut(targetScale = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 36.dp)
                        .graphicsLayer {
                            translationY = (touchYPx - bubbleSizePx / 2f)
                                .coerceIn(0f, (railHeightPx - bubbleSizePx).coerceAtLeast(0f))
                            clip = false
                        },
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 28.dp,
                            topEnd = 28.dp,
                            bottomStart = 28.dp,
                            bottomEnd = 8.dp,
                        ),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(bubbleSizeDp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = bubbleLetter,
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContactRowCard(
    contact: ContactItem,
    index: Int,
    groupSize: Int,
    onRowClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCallClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val isNarrow = LocalConfiguration.current.screenWidthDp < 360
    val starScale by animateFloatAsState(
        targetValue = if (contact.isStarred) 1.12f else 1.0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 560f),
        label = "contact_star_scale",
    )
    val starTint by animateColorAsState(
        targetValue = if (contact.isStarred) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        },
        label = "contact_star_tint",
    )
    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        onClick = onRowClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isNarrow) 12.dp else 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContactAvatar(
                name = contact.displayName,
                photoUri = contact.photoUri,
                size = 44.dp,
                isFavorite = contact.isStarred,
            )
            Spacer(modifier = Modifier.width(if (isNarrow) 10.dp else 12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = if (contact.allNumbers.size > 1) {
                    "${contact.formattedPrimaryNumber} (+${contact.allNumbers.size - 1})"
                } else {
                    contact.formattedPrimaryNumber
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleFavorite()
                },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = if (contact.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(R.string.tab_favorites),
                    tint = starTint,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            scaleX = starScale
                            scaleY = starScale
                        },
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            ExpressiveCallCircleButton(
                onClick = onCallClick,
                contentDescription = stringResource(R.string.dialpad_call),
            )
        }
    }
}
