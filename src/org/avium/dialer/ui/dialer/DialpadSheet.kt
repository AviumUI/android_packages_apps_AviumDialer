package org.avium.dialer.ui.dialer

import android.media.AudioManager
import android.media.ToneGenerator
import android.telecom.PhoneAccountHandle
import android.telephony.PhoneNumberUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.avium.dialer.R
import org.avium.dialer.data.PhoneIntelligence
import org.avium.dialer.data.SimAccountOption
import org.avium.dialer.data.T9Match
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface
import org.avium.dialer.ui.components.MorphingDialpadKey
import org.avium.dialer.ui.components.SimSlotIcon
import org.avium.dialer.ui.theme.AviumDialerColors
import org.avium.dialer.ui.theme.simSlotAccent
import java.util.Locale

private data class KeypadKeySpec(
    val digit: String,
    val letters: String,
    val tone: Int,
)

private val DIALPAD_ROWS = listOf(
    listOf(
        KeypadKeySpec("1", "∞", ToneGenerator.TONE_DTMF_1),
        KeypadKeySpec("2", "ABC", ToneGenerator.TONE_DTMF_2),
        KeypadKeySpec("3", "DEF", ToneGenerator.TONE_DTMF_3),
    ),
    listOf(
        KeypadKeySpec("4", "GHI", ToneGenerator.TONE_DTMF_4),
        KeypadKeySpec("5", "JKL", ToneGenerator.TONE_DTMF_5),
        KeypadKeySpec("6", "MNO", ToneGenerator.TONE_DTMF_6),
    ),
    listOf(
        KeypadKeySpec("7", "PQRS", ToneGenerator.TONE_DTMF_7),
        KeypadKeySpec("8", "TUV", ToneGenerator.TONE_DTMF_8),
        KeypadKeySpec("9", "WXYZ", ToneGenerator.TONE_DTMF_9),
    ),
    listOf(
        KeypadKeySpec("*", ",", ToneGenerator.TONE_DTMF_S),
        KeypadKeySpec("0", "+", ToneGenerator.TONE_DTMF_0),
        KeypadKeySpec("#", ";", ToneGenerator.TONE_DTMF_P),
    ),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialpadSheet(
    digits: String,
    t9Matches: List<T9Match>,
    dialpadTonesEnabled: Boolean,
    hasMultipleSims: Boolean,
    simAccounts: List<SimAccountOption> = emptyList(),
    onDigitPress: (String) -> Unit,
    onPasteDigits: (String) -> Unit,
    onFillNumber: (String) -> Unit = onPasteDigits,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
    onCallClick: (String) -> Unit,
    onCallWithSim: (String, PhoneAccountHandle) -> Unit = { num, _ -> onCallClick(num) },
    onCallLongPress: (String) -> Unit,
    onVoicemailLongPress: () -> Unit,
    onAddContact: (String) -> Unit,
    onSendSms: (String) -> Unit,
    onCopiedNotice: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isNarrow = configuration.screenWidthDp < 360
    val screenHeightDp = configuration.screenHeightDp
    val compactHeight = screenHeightDp < 580
    val keyHeight = when {
        screenHeightDp < 440 -> 44.dp
        compactHeight -> 48.dp
        else -> 60.dp
    }
    val keypadRowGap = if (compactHeight) 6.dp else 8.dp
    val keypadColGap = if (isNarrow) 8.dp else 12.dp
    val scrollState = rememberScrollState()
    val audioManager = remember(context) {
        context.getSystemService(AudioManager::class.java)
    }

    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 72) }.getOrNull()
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { toneGenerator?.release() }
        }
    }

    val formattedDigits = remember(digits) {
        if (digits.isEmpty() || digits.contains('*') || digits.contains('#') ||
            digits.contains(',') || digits.contains(';')
        ) {
            digits
        } else {
            runCatching {
                PhoneNumberUtils.formatNumber(digits, Locale.getDefault().country) ?: digits
            }.getOrDefault(digits)
        }
    }

    LaunchedEffect(formattedDigits) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    fun playTone(tone: Int) {
        if (!dialpadTonesEnabled) return
        val ringerNormal = audioManager == null ||
            audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL
        if (!ringerNormal) return
        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.startTone(tone, 110)
        }
    }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(
                    top = if (compactHeight) 4.dp else 8.dp,
                    bottom = if (compactHeight) 8.dp else 14.dp,
                ),
        ) {
            // Drag Handle + Collapse Row
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(if (compactHeight) 28.dp else 34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live T9 Matches (up to 5 scrollable; tap row to fill dialpad, tap phone icon to call)
            AnimatedVisibility(
                visible = t9Matches.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                val visibleMatches = t9Matches.take(if (compactHeight) 2 else 5)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (compactHeight) 112.dp else 196.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    visibleMatches.forEachIndexed { idx, match ->
                        T9MatchRow(
                            match = match,
                            index = idx,
                            groupSize = visibleMatches.size,
                            onFill = { onFillNumber(match.number) },
                            onCall = { onCallClick(match.number) },
                        )
                    }
                }
            }

            // Quick Actions when digits entered
            AnimatedVisibility(
                visible = digits.isNotBlank(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    ExpressivePressSurface(
                        onClick = { onAddContact(digits) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        pressedScale = 0.94f,
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.dialpad_add_contact),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    ExpressivePressSurface(
                        onClick = { onSendSms(digits) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        pressedScale = 0.94f,
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Message,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.dialpad_send_sms),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Expressive Number Display Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Paste / Copy button
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (digits.isNotBlank()) {
                            CallFormatting.copyToClipboard(context, digits)
                            onCopiedNotice()
                        } else {
                            CallFormatting.readClipboardPhoneText(context)?.let(onPasteDigits)
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (digits.isNotBlank()) {
                            Icons.Rounded.ContentCopy
                        } else {
                            Icons.Rounded.ContentPaste
                        },
                        contentDescription = stringResource(
                            if (digits.isNotBlank()) R.string.dialpad_copy else R.string.dialpad_paste,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Horizontally scrollable tabular digits
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(scrollState),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = formattedDigits.ifEmpty { " " },
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = when {
                                compactHeight -> if (formattedDigits.length > 14) 20.sp else 24.sp
                                formattedDigits.length > 14 -> 24.sp
                                else -> 32.sp
                            },
                            fontFeatureSettings = "tnum",
                            letterSpacing = 1.2.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }

                // Backspace (long-press clears all)
                Box(
                    modifier = Modifier
                        .size(if (compactHeight) 42.dp else 48.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBackspace()
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onClearAll()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = stringResource(R.string.dialpad_backspace),
                        tint = if (digits.isNotEmpty()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            val dialpadHint = remember(digits) {
                if (digits.length >= 3) {
                    val cid = PhoneIntelligence.resolveCallerId(context, digits, isInContacts = false)
                    val attr = PhoneIntelligence.resolveAttribution(context, digits)
                    val label = listOfNotNull(cid?.label, attr).distinct().joinToString(" · ")
                    if (label.isNotBlank()) Triple(label, cid?.isSpamOrRisk == true, cid?.isVerified == true) else null
                } else {
                    null
                }
            }
            if (dialpadHint != null) {
                val (hintText, isRisk, isVerified) = dialpadHint
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = when {
                            isRisk -> MaterialTheme.colorScheme.errorContainer
                            isVerified -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = when {
                            isRisk -> MaterialTheme.colorScheme.onErrorContainer
                            isVerified -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isRisk || isVerified) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (compactHeight) 4.dp else 8.dp))

            // 3x4 Morphing MD3E Keypad Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isNarrow) 12.dp else 20.dp,
                        vertical = if (compactHeight) 4.dp else 6.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(keypadRowGap),
            ) {
                DIALPAD_ROWS.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(keypadColGap),
                    ) {
                        row.forEach { spec ->
                            val longPressAction: (() -> Unit)? = when (spec.digit) {
                                "0" -> {
                                    {
                                        playTone(ToneGenerator.TONE_DTMF_0)
                                        onDigitPress("+")
                                    }
                                }
                                "1" -> {
                                    {
                                        playTone(ToneGenerator.TONE_DTMF_1)
                                        onVoicemailLongPress()
                                    }
                                }
                                "*" -> {
                                    {
                                        playTone(ToneGenerator.TONE_DTMF_S)
                                        onDigitPress(",")
                                    }
                                }
                                "#" -> {
                                    {
                                        playTone(ToneGenerator.TONE_DTMF_P)
                                        onDigitPress(";")
                                    }
                                }
                                else -> null
                            }

                            MorphingDialpadKey(
                                digit = spec.digit,
                                letters = spec.letters,
                                onPress = {
                                    playTone(spec.tone)
                                    onDigitPress(spec.digit)
                                },
                                onLongPress = longPressAction,
                                modifier = Modifier.weight(1f),
                                height = keyHeight,
                                containerColor = MaterialTheme.colorScheme.surfaceBright,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (compactHeight) 4.dp else 6.dp))

            // Expressive Call Button(s): side-by-side 1-tap SIM 1 / SIM 2 pills on Dual-SIM
            if (simAccounts.size == 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isNarrow) 12.dp else 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 8.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    simAccounts.forEach { sim ->
                        val simColor = sim.accentColor?.let { Color(it) }
                            ?: MaterialTheme.colorScheme.simSlotAccent(sim.slotIndex)
                        val simContentColor = if (sim.accentColor != null) {
                            Color.White
                        } else if (sim.slotIndex == 1) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onTertiary
                        }
                        ExpressivePressSurface(
                            onClick = { onCallWithSim(digits, sim.handle) },
                            shape = RoundedCornerShape(28.dp),
                            color = simColor,
                            contentColor = simContentColor,
                            pressedScale = 0.94f,
                            hapticType = HapticFeedbackType.LongPress,
                            modifier = Modifier
                                .weight(1f)
                                .height(if (compactHeight) 48.dp else 56.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = if (isNarrow) 8.dp else 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SimSlotIcon(
                                    slotIndex = sim.slotIndex,
                                    tint = simContentColor,
                                    digitColor = simColor,
                                    size = 20.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = sim.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = simContentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isNarrow) 124.dp else 136.dp)
                            .height(if (compactHeight) 48.dp else 56.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(AviumDialerColors.CallGreen)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true, color = Color.White),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCallClick(digits)
                                },
                                onLongClick = if (hasMultipleSims) {
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onCallLongPress(digits)
                                    }
                                } else {
                                    null
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.dialpad_call),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (hasMultipleSims) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.dialpad_sim_longpress_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun T9MatchRow(
    match: T9Match,
    index: Int,
    groupSize: Int,
    onFill: () -> Unit,
    onCall: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val highlightColor = MaterialTheme.colorScheme.primary
    val annotatedNumber = remember(match.formattedNumber, match.matchedNumberRange, highlightColor) {
        buildAnnotatedString {
            val range = match.matchedNumberRange
            if (range != null && range.first >= 0 && range.last < match.formattedNumber.length) {
                append(match.formattedNumber.substring(0, range.first))
                withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
                    append(match.formattedNumber.substring(range.first, range.last + 1))
                }
                append(match.formattedNumber.substring(range.last + 1))
            } else {
                append(match.formattedNumber)
            }
        }
    }

    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        outerRadius = 20.dp,
        innerRadius = 6.dp,
        onClick = onFill,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContactAvatar(
                name = match.displayName,
                photoUri = match.photoUri,
                size = 36.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = match.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = annotatedNumber,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCall()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Phone,
                    contentDescription = stringResource(R.string.dialpad_call),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
