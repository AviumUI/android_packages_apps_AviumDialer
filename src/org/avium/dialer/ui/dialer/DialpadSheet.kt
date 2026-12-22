package org.avium.dialer.ui.dialer

import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import org.avium.dialer.data.T9Match
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.MorphingDialpadKey
import org.avium.dialer.ui.theme.AviumDialerColors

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
        KeypadKeySpec("*", "", ToneGenerator.TONE_DTMF_S),
        KeypadKeySpec("0", "+", ToneGenerator.TONE_DTMF_0),
        KeypadKeySpec("#", "", ToneGenerator.TONE_DTMF_P),
    ),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialpadSheet(
    digits: String,
    t9Matches: List<T9Match>,
    onDigitPress: (String) -> Unit,
    onPasteDigits: (String) -> Unit,
    onBackspace: () -> Unit,
    onClearAll: () -> Unit,
    onCallClick: (String) -> Unit,
    onVoicemailLongPress: () -> Unit,
    onAddContact: (String) -> Unit,
    onSendSms: (String) -> Unit,
    onCopiedNotice: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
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

    LaunchedEffect(digits) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    fun playTone(tone: Int) {
        val ringerNormal = audioManager == null ||
            audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL
        if (!ringerNormal) return
        val dtmfEnabled = runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.DTMF_TONE_WHEN_DIALING,
                1,
            ) == 1
        }.getOrDefault(true)
        if (!dtmfEnabled) return
        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.startTone(tone, 110)
        }
    }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp,
        shadowElevation = 18.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 14.dp),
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
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live T9 Matches
            AnimatedVisibility(
                visible = t9Matches.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 176.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(t9Matches, key = { it.id }) { match ->
                        T9MatchRow(
                            match = match,
                            onSelect = { onCallClick(match.number) },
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
                    Surface(
                        onClick = { onAddContact(digits) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            )
                        }
                    }

                    Surface(
                        onClick = { onSendSms(digits) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                            )
                        }
                    }
                }
            }

            // Expressive Number Display Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Paste / Copy button
                IconButton(
                    onClick = {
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
                        text = digits.ifEmpty { " " },
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = if (digits.length > 13) 26.sp else 34.sp,
                            fontFeatureSettings = "tnum",
                            letterSpacing = 1.5.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }

                // Backspace (long-press clears all)
                Box(
                    modifier = Modifier
                        .size(48.dp)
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

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )

            // 3x4 Morphing MD3E Keypad Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DIALPAD_ROWS.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                height = 58.dp,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Vivid Expressive Pill Call Button
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCallClick(digits)
                    },
                    shape = RoundedCornerShape(32.dp),
                    color = AviumDialerColors.CallGreen,
                    contentColor = Color.White,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .width(136.dp)
                        .height(58.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dialpad_call),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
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
    onSelect: () -> Unit,
) {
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

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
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
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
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
