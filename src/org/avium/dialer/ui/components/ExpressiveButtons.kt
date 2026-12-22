package org.avium.dialer.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import kotlin.math.exp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Material 3 Expressive segmented list item corner geometry.
 * Outer ends of a section use generous 24dp corners; adjacent items inside a group
 * share tight 6dp inner corners separated by a 2dp gap.
 */
fun md3eSegmentedShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp,
): RoundedCornerShape {
    if (count <= 1) return RoundedCornerShape(outerRadius)
    return when (index) {
        0 -> RoundedCornerShape(
            topStart = outerRadius,
            topEnd = outerRadius,
            bottomStart = innerRadius,
            bottomEnd = innerRadius,
        )
        count - 1 -> RoundedCornerShape(
            topStart = innerRadius,
            topEnd = innerRadius,
            bottomStart = outerRadius,
            bottomEnd = outerRadius,
        )
        else -> RoundedCornerShape(innerRadius)
    }
}

/**
 * Material 3 Expressive segmented list card with dynamic corner morphing on press,
 * subtle spring scale feedback, bounded ripple, and crisp haptic response.
 */
@Composable
fun ExpressiveSegmentedItemSurface(
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    hapticEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val isTop = count <= 1 || index == 0
    val isBottom = count <= 1 || index == count - 1

    val topRadius by animateDpAsState(
        targetValue = when {
            isTop -> if (isPressed) (outerRadius - 4.dp).coerceAtLeast(12.dp) else outerRadius
            isPressed -> 14.dp
            else -> innerRadius
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f,
        ),
        label = "md3e_seg_top_r",
    )
    val bottomRadius by animateDpAsState(
        targetValue = when {
            isBottom -> if (isPressed) (outerRadius - 4.dp).coerceAtLeast(12.dp) else outerRadius
            isPressed -> 14.dp
            else -> innerRadius
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f,
        ),
        label = "md3e_seg_bot_r",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 560f),
        label = "md3e_seg_scale",
    )

    val shape = RoundedCornerShape(
        topStart = topRadius.coerceAtLeast(0.dp),
        topEnd = topRadius.coerceAtLeast(0.dp),
        bottomStart = bottomRadius.coerceAtLeast(0.dp),
        bottomEnd = bottomRadius.coerceAtLeast(0.dp),
    )

    Surface(
        onClick = {
            if (hapticEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        content = content,
    )
}

/**
 * Reusable MD3E tactile surface with spring press scale and crisp haptic feedback.
 */
@Composable
fun ExpressivePressSurface(
    onClick: () -> Unit,
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    hapticType: HapticFeedbackType? = HapticFeedbackType.TextHandleMove,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 560f),
        label = "expressive_press_scale",
    )

    Surface(
        onClick = {
            if (hapticType != null) {
                haptic.performHapticFeedback(hapticType)
            }
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = shape,
        color = color,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        content = content,
    )
}

/**
 * Expressive circular call action button that morphs into a squircle with spring bounce
 * and haptic feedback on press.
 */
@Composable
fun ExpressiveCallCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    size: Dp = 42.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 580f),
        label = "call_btn_scale",
    )
    val corner by animateDpAsState(
        targetValue = if (isPressed) 13.dp else (size / 2),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 560f,
        ),
        label = "call_btn_corner",
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Phone,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MorphingDialpadKey(
    digit: String,
    letters: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    height: Dp = 60.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    subLabelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) (height * 0.28f).coerceAtLeast(12.dp) else (height / 2).coerceAtMost(32.dp),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f),
        label = "key_corner",
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 560f),
        label = "key_scale",
    )

    val shape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPress()
                },
                onLongClick = if (onLongPress != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    }
                } else {
                    null
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val compactKey = height < 52.dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = digit,
                color = contentColor,
                fontSize = if (compactKey) 21.sp else 24.sp,
                lineHeight = if (compactKey) 23.sp else 26.sp,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum",
                ),
            )
            if (letters.isNotEmpty()) {
                Text(
                    text = letters,
                    color = subLabelColor,
                    fontSize = if (compactKey) 9.sp else 10.sp,
                    lineHeight = if (compactKey) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.1.sp,
                )
            }
        }
    }
}

/**
 * Crisp Material SIM card silhouette tinted per SIM slot with the slot digit ("1", "2")
 * centered inside the card body. Digit size scales with icon dp (immune to fontScale overflow).
 */
@Composable
fun SimSlotIcon(
    slotIndex: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    digitColor: Color = Color.White,
    size: Dp = 18.dp,
) {
    val density = LocalDensity.current
    val digitSizeSp = with(density) { (size * 0.46f).toSp() }
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.SimCard,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size),
        )
        Text(
            text = slotIndex.toString(),
            color = digitColor,
            fontSize = digitSizeSp,
            lineHeight = digitSizeSp,
            fontWeight = FontWeight.ExtraBold,
            softWrap = false,
            maxLines = 1,
            modifier = Modifier.padding(top = size * 0.10f),
        )
    }
}

private enum class AviumPtrPhase {
    IDLE,
    PULLING,
    READY,
    REFRESHING,
    DONE,
}

/**
 * Custom MD3E elastic pull-to-refresh container with rubber-band resistance,
 * content displacement, threshold haptic detent, official ContainedLoadingIndicator
 * morphing, and brief completion confirmation before spring-back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AviumPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme

    val triggerPx = with(density) { 74.dp.toPx() }
    val maxPullPx = with(density) { 124.dp.toPx() }
    val restingPx = with(density) { 64.dp.toPx() }

    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val latestIsRefreshing by rememberUpdatedState(isRefreshing)

    val offsetAnim = remember { Animatable(0f) }
    var rawPullPx by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableStateOf(AviumPtrPhase.IDLE) }

    fun rubberBand(raw: Float): Float {
        if (raw <= 0f) return 0f
        return (maxPullPx * (1.0 - exp((-raw / (maxPullPx * 1.35f)).toDouble()))).toFloat()
    }

    LaunchedEffect(phase) {
        when (phase) {
            AviumPtrPhase.REFRESHING -> {
                val startedAt = SystemClock.uptimeMillis()
                val minVisualMs = 460L
                // Give ViewModel a short grace window to flip isRefreshing -> true, then wait for completion.
                delay(140L)
                if (latestIsRefreshing) {
                    withTimeoutOrNull(3500L) {
                        snapshotFlow { latestIsRefreshing }.first { !it }
                    }
                }
                val remaining = (minVisualMs - (SystemClock.uptimeMillis() - startedAt)).coerceAtLeast(0L)
                if (remaining > 0L) delay(remaining)
                phase = AviumPtrPhase.DONE
            }
            AviumPtrPhase.DONE -> {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                delay(420L)
                rawPullPx = 0f
                offsetAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                )
                phase = AviumPtrPhase.IDLE
            }
            else -> Unit
        }
    }

    val nestedScrollConnection = remember(triggerPx, maxPullPx, restingPx, motionScheme) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!latestEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                if ((phase == AviumPtrPhase.PULLING || phase == AviumPtrPhase.READY) && available.y < 0f && rawPullPx > 0f) {
                    val prevVisual = offsetAnim.value
                    rawPullPx = (rawPullPx + available.y).coerceAtLeast(0f)
                    val newVisual = rubberBand(rawPullPx)
                    scope.launch { offsetAnim.snapTo(newVisual) }
                    if (newVisual <= 0.5f) {
                        phase = AviumPtrPhase.IDLE
                    } else if (newVisual < triggerPx && phase == AviumPtrPhase.READY) {
                        phase = AviumPtrPhase.PULLING
                    }
                    return Offset(0f, (newVisual - prevVisual).coerceAtLeast(available.y))
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!latestEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                if (phase == AviumPtrPhase.REFRESHING || phase == AviumPtrPhase.DONE) return Offset.Zero
                if (available.y > 0f) {
                    rawPullPx = (rawPullPx + available.y).coerceAtMost(maxPullPx * 5f)
                    val newVisual = rubberBand(rawPullPx)
                    scope.launch { offsetAnim.snapTo(newVisual) }
                    if (newVisual >= triggerPx) {
                        if (phase != AviumPtrPhase.READY) {
                            phase = AviumPtrPhase.READY
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    } else if (newVisual > 1f) {
                        phase = AviumPtrPhase.PULLING
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!latestEnabled) return Velocity.Zero
                return when (phase) {
                    AviumPtrPhase.READY -> {
                        phase = AviumPtrPhase.REFRESHING
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnRefresh()
                        scope.launch {
                            offsetAnim.animateTo(
                                targetValue = restingPx,
                                animationSpec = motionScheme.fastSpatialSpec(),
                            )
                        }
                        Velocity(0f, available.y)
                    }
                    AviumPtrPhase.PULLING -> {
                        rawPullPx = 0f
                        phase = AviumPtrPhase.IDLE
                        scope.launch {
                            offsetAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = motionScheme.defaultSpatialSpec(),
                            )
                        }
                        Velocity(0f, available.y)
                    }
                    else -> Velocity.Zero
                }
            }
        }
    }

    val currentOffset = offsetAnim.value
    val pullProgress = (currentOffset / triggerPx).coerceIn(0f, 1f)
    val pillScale by animateFloatAsState(
        targetValue = when (phase) {
            AviumPtrPhase.READY -> 1.06f
            AviumPtrPhase.DONE -> 1.03f
            else -> 1f
        },
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "avium_ptr_pill_scale",
    )
    val pillBg by animateColorAsState(
        targetValue = when (phase) {
            AviumPtrPhase.READY -> MaterialTheme.colorScheme.primaryContainer
            AviumPtrPhase.REFRESHING -> MaterialTheme.colorScheme.secondaryContainer
            AviumPtrPhase.DONE -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "avium_ptr_pill_bg",
    )
    val pillFg by animateColorAsState(
        targetValue = when (phase) {
            AviumPtrPhase.READY -> MaterialTheme.colorScheme.onPrimaryContainer
            AviumPtrPhase.REFRESHING -> MaterialTheme.colorScheme.onSecondaryContainer
            AviumPtrPhase.DONE -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "avium_ptr_pill_fg",
    )

    Box(
        modifier = modifier
            .clipToBounds()
            .nestedScroll(nestedScrollConnection),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = currentOffset
                },
            content = content,
        )

        if (currentOffset > 2f || phase == AviumPtrPhase.REFRESHING || phase == AviumPtrPhase.DONE) {
            val revealAlpha = (currentOffset / (triggerPx * 0.42f)).coerceIn(0f, 1f)
            val revealScale = (0.72f + 0.28f * revealAlpha) * pillScale
            Surface(
                shape = CircleShape,
                color = pillBg,
                contentColor = pillFg,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val centerY = (currentOffset - size.height) * 0.5f
                        translationY = centerY.coerceAtLeast(with(density) { 6.dp.toPx() })
                        alpha = revealAlpha
                        scaleX = revealScale
                        scaleY = revealScale
                    },
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (phase) {
                        AviumPtrPhase.REFRESHING -> {
                            ContainedLoadingIndicator(
                                modifier = Modifier.size(28.dp),
                                containerColor = pillFg.copy(alpha = 0.14f),
                                indicatorColor = pillFg,
                            )
                        }
                        AviumPtrPhase.DONE -> {
                            Box(
                                modifier = Modifier.size(28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = pillFg,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        else -> {
                            ContainedLoadingIndicator(
                                progress = { pullProgress },
                                modifier = Modifier.size(28.dp),
                                containerColor = pillFg.copy(alpha = 0.12f),
                                indicatorColor = pillFg,
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = phase,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith
                                (fadeOut() + scaleOut(targetScale = 0.94f))
                        },
                        label = "avium_ptr_label",
                    ) { curPhase ->
                        val labelRes = when (curPhase) {
                            AviumPtrPhase.READY -> org.avium.dialer.R.string.avium_ptr_release
                            AviumPtrPhase.REFRESHING -> org.avium.dialer.R.string.avium_ptr_refreshing
                            AviumPtrPhase.DONE -> org.avium.dialer.R.string.avium_ptr_done
                            else -> org.avium.dialer.R.string.avium_ptr_pull
                        }
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (curPhase == AviumPtrPhase.READY || curPhase == AviumPtrPhase.DONE) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Medium
                                },
                            ),
                            color = pillFg,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
