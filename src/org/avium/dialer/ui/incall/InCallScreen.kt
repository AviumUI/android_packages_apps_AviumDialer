package org.avium.dialer.ui.incall

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.avium.dialer.R
import org.avium.dialer.telecom.AudioEndpointType
import org.avium.dialer.telecom.AudioEndpointUi
import org.avium.dialer.telecom.CallInfo
import org.avium.dialer.telecom.CallManager
import org.avium.dialer.telecom.CallStatus
import org.avium.dialer.telecom.InCallUiState
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.MorphingDialpadKey
import org.avium.dialer.ui.theme.AviumDialerColors

private val IN_CALL_DTMF_ROWS = listOf(
    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
    listOf("*" to "", "0" to "+", "#" to ""),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InCallScreen(
    state: InCallUiState,
    onAddCallClick: () -> Unit,
    onOpenContactsClick: () -> Unit,
) {
    val call = state.primaryCall
    val haptic = LocalHapticFeedback.current
    var showKeypad by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showQuickReplySheet by remember { mutableStateOf(false) }

    BackHandler(enabled = showKeypad) {
        showKeypad = false
    }

    LaunchedEffect(call?.status) {
        if (call?.status == CallStatus.RINGING) {
            showKeypad = false
        }
    }

    // Live ticking chronometer guarded strictly by connectTimeMillis > 0L
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(call?.status, call?.connectTimeMillis) {
        if (call?.status == CallStatus.ACTIVE && call.connectTimeMillis > 0L) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 64) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { toneGenerator?.release() }
        }
    }

    val primaryGlow = MaterialTheme.colorScheme.primary
    val bgBrush = remember(primaryGlow) {
        Brush.verticalGradient(
            colors = listOf(
                AviumDialerColors.InCallBgTop,
                Color(0xFF11161F),
                AviumDialerColors.InCallBgBottom,
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Secondary / Held Call Banner
            val secondary = state.secondaryCall
            if (secondary != null) {
                SecondaryCallBanner(
                    secondary = secondary,
                    primaryIsRinging = call?.status == CallStatus.RINGING,
                    canMerge = call?.canMerge == true,
                    onSwap = { CallManager.swapCalls() },
                    onMerge = { CallManager.mergeConference() },
                )
                Spacer(modifier = Modifier.height(14.dp))
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Caller Identity & Pulsing Avatar Halo
            if (call != null) {
                CallerHeaderSection(
                    call = call,
                    nowMillis = nowMillis,
                    compact = showKeypad,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Controls Area: Ringing vs Active / Keypad
            if (call != null) {
                if (call.status == CallStatus.RINGING) {
                    IncomingCallControls(
                        onAnswer = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            CallManager.answer(call.id)
                        },
                        onDecline = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            CallManager.reject(call.id)
                        },
                        onQuickReply = { showQuickReplySheet = true },
                    )
                } else {
                    AnimatedContent(
                        targetState = showKeypad,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "incall_controls_or_keypad",
                    ) { keypadVisible ->
                        if (keypadVisible) {
                            InCallDtmfSection(
                                typedDigits = state.dtmfTyped,
                                onDigit = { ch ->
                                    runCatching {
                                        toneGenerator?.stopTone()
                                        toneGenerator?.startTone(dtmfToneFor(ch), 110)
                                    }
                                    CallManager.playDtmf(ch)
                                },
                                onHide = { showKeypad = false },
                            )
                        } else {
                            ActiveCallActionGrid(
                                call = call,
                                state = state,
                                onToggleMute = { CallManager.toggleMute() },
                                onOpenKeypad = { showKeypad = true },
                                onAudioClick = {
                                    if (state.availableEndpoints.size > 2) {
                                        showAudioSheet = true
                                    } else {
                                        CallManager.toggleSpeaker()
                                    }
                                },
                                onToggleHold = { CallManager.toggleHold(call.id) },
                                onAddCall = onAddCallClick,
                                onSwapOrMergeOrContacts = {
                                    when {
                                        state.secondaryCall != null && call.canMerge ->
                                            CallManager.mergeConference()
                                        state.secondaryCall != null ->
                                            CallManager.swapCalls()
                                        else -> onOpenContactsClick()
                                    }
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(26.dp))

                    // Expressive Large Rounded Red Hang Up Pill (128dp x 64dp)
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            CallManager.disconnect(call.id)
                        },
                        shape = RoundedCornerShape(34.dp),
                        color = AviumDialerColors.CallRed,
                        contentColor = Color.White,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .width(132.dp)
                            .height(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = stringResource(R.string.incall_hang_up),
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }

    // Audio Route Picker Bottom Sheet
    if (showAudioSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAudioSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.audio_route_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                state.availableEndpoints.forEach { endpoint ->
                    val selected = endpoint.id == state.currentEndpoint.id ||
                        (endpoint.type == state.currentEndpoint.type && endpoint.name == state.currentEndpoint.name)
                    AudioRouteRow(
                        endpoint = endpoint,
                        selected = selected,
                        onClick = {
                            CallManager.selectAudioEndpoint(endpoint)
                            showAudioSheet = false
                        },
                    )
                }
            }
        }
    }

    // Quick Reject with SMS Sheet
    if (showQuickReplySheet && call != null) {
        val replies = listOf(
            stringResource(R.string.quick_reply_1),
            stringResource(R.string.quick_reply_2),
            stringResource(R.string.quick_reply_3),
            stringResource(R.string.quick_reply_4),
        )
        ModalBottomSheet(
            onDismissRequest = { showQuickReplySheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.quick_reply_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                replies.forEach { reply ->
                    Surface(
                        onClick = {
                            showQuickReplySheet = false
                            CallManager.reject(call.id, reply)
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = reply,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }

    // Post-Dial Wait Dialog
    val postDial = state.postDialPrompt
    if (postDial != null) {
        AlertDialog(
            onDismissRequest = { CallManager.respondPostDial(false) },
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.post_dial_title)) },
            text = {
                Text(stringResource(R.string.post_dial_message, postDial.remainingDigits))
            },
            confirmButton = {
                TextButton(onClick = { CallManager.respondPostDial(true) }) {
                    Text(stringResource(R.string.post_dial_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { CallManager.respondPostDial(false) }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }
}

@Composable
private fun SecondaryCallBanner(
    secondary: CallInfo,
    primaryIsRinging: Boolean,
    canMerge: Boolean,
    onSwap: () -> Unit,
    onMerge: () -> Unit,
) {
    val secondaryStatusRes = when (secondary.status) {
        CallStatus.RINGING -> R.string.incall_state_ringing
        CallStatus.DIALING, CallStatus.NEW -> R.string.incall_state_dialing
        CallStatus.CONNECTING -> R.string.incall_state_connecting
        CallStatus.ACTIVE -> R.string.notif_text_active
        CallStatus.DISCONNECTING -> R.string.incall_state_disconnecting
        CallStatus.DISCONNECTED -> R.string.incall_state_disconnected
        CallStatus.HOLDING -> R.string.incall_state_holding
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.White.copy(alpha = 0.10f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = secondary.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(secondaryStatusRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
            if (!primaryIsRinging) {
                Surface(
                    onClick = onSwap,
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                ) {
                    Text(
                        text = stringResource(R.string.incall_swap),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                if (canMerge) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        onClick = onMerge,
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.incall_merge),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallerHeaderSection(
    call: CallInfo,
    nowMillis: Long,
    compact: Boolean,
) {
    val isPulsing = call.status == CallStatus.RINGING ||
        call.status == CallStatus.DIALING ||
        call.status == CallStatus.CONNECTING

    val infiniteTransition = rememberInfiniteTransition(label = "avatar_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_scale",
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_alpha",
    )

    val statusText = when (call.status) {
        CallStatus.RINGING -> stringResource(R.string.incall_state_ringing)
        CallStatus.DIALING, CallStatus.NEW -> stringResource(R.string.incall_state_dialing)
        CallStatus.CONNECTING -> stringResource(R.string.incall_state_connecting)
        CallStatus.HOLDING -> stringResource(R.string.incall_state_holding)
        CallStatus.DISCONNECTING -> stringResource(R.string.incall_state_disconnecting)
        CallStatus.DISCONNECTED -> stringResource(R.string.incall_state_disconnected)
        CallStatus.ACTIVE -> {
            if (call.connectTimeMillis > 0L) {
                CallFormatting.formatChronometer(nowMillis - call.connectTimeMillis)
            } else {
                stringResource(R.string.notif_text_active)
            }
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (!compact) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(134.dp),
            ) {
                if (isPulsing) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .border(2.5.dp, primaryColor.copy(alpha = pulseAlpha), CircleShape),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .border(2.dp, primaryColor.copy(alpha = 0.78f), CircleShape)
                        .padding(5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ContactAvatar(
                        name = call.displayName,
                        photoUri = call.photoUri,
                        size = 98.dp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        Text(
            text = call.displayName,
            style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        val subtitleParts = buildList {
            if (call.number.isNotBlank() && call.number != call.displayName) add(call.number)
            if (call.isHdVoice) add(stringResource(R.string.incall_hd_badge))
            if (call.isWifiCall) add(stringResource(R.string.incall_wifi_badge))
            if (!call.simLabel.isNullOrBlank()) add(call.simLabel)
        }
        if (subtitleParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitleParts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.74f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Status / Live Chronometer Pill
        val isActive = call.status == CallStatus.ACTIVE
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (isActive) {
                AviumDialerColors.CallGreenBright.copy(alpha = 0.18f)
            } else {
                Color.White.copy(alpha = 0.12f)
            },
        ) {
            Text(
                text = if (isActive) {
                    "$statusText · ${stringResource(R.string.incall_live_synced)}"
                } else {
                    statusText
                },
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = if (isActive) AviumDialerColors.CallGreenBright else Color.White,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun IncomingCallControls(
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onQuickReply: () -> Unit,
) {
    val pulseTransition = rememberInfiniteTransition(label = "answer_pulse")
    val answerScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "answer_scale",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp),
    ) {
        // Quick SMS Reply Pill
        Surface(
            onClick = onQuickReply,
            shape = RoundedCornerShape(24.dp),
            color = Color.White.copy(alpha = 0.14f),
            contentColor = Color.White,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Message,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.incall_reply_sms),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Decline & Answer Expressive Pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = onDecline,
                    shape = RoundedCornerShape(34.dp),
                    color = AviumDialerColors.CallRed,
                    contentColor = Color.White,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .width(120.dp)
                        .height(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = stringResource(R.string.incall_decline),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.incall_decline),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = onAnswer,
                    shape = RoundedCornerShape(34.dp),
                    color = AviumDialerColors.CallGreen,
                    contentColor = Color.White,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .scale(answerScale)
                        .width(120.dp)
                        .height(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = stringResource(R.string.incall_answer),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.incall_answer),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun ActiveCallActionGrid(
    call: CallInfo,
    state: InCallUiState,
    onToggleMute: () -> Unit,
    onOpenKeypad: () -> Unit,
    onAudioClick: () -> Unit,
    onToggleHold: () -> Unit,
    onAddCall: () -> Unit,
    onSwapOrMergeOrContacts: () -> Unit,
) {
    val isHolding = call.status == CallStatus.HOLDING
    val audioIcon = when (state.currentEndpoint.type) {
        AudioEndpointType.SPEAKER -> Icons.Rounded.VolumeUp
        AudioEndpointType.BLUETOOTH -> Icons.Rounded.Bluetooth
        AudioEndpointType.WIRED_HEADSET -> Icons.Rounded.Headphones
        else -> Icons.Rounded.VolumeUp
    }
    val audioLabel = when {
        state.availableEndpoints.size > 2 -> stringResource(R.string.incall_audio)
        else -> stringResource(R.string.incall_speaker)
    }
    val audioHighlighted = state.currentEndpoint.type != AudioEndpointType.EARPIECE

    val sixthIcon: ImageVector
    val sixthLabel: String
    when {
        state.secondaryCall != null && call.canMerge -> {
            sixthIcon = Icons.Rounded.CallMerge
            sixthLabel = stringResource(R.string.incall_merge)
        }
        state.secondaryCall != null -> {
            sixthIcon = Icons.Rounded.SwapCalls
            sixthLabel = stringResource(R.string.incall_swap)
        }
        else -> {
            sixthIcon = Icons.Rounded.People
            sixthLabel = stringResource(R.string.incall_contacts)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            InCallPillActionButton(
                icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                label = stringResource(R.string.incall_mute),
                active = state.isMuted,
                enabled = call.canMute,
                onClick = onToggleMute,
            )
            InCallPillActionButton(
                icon = Icons.Rounded.Dialpad,
                label = stringResource(R.string.incall_keypad),
                active = false,
                enabled = true,
                onClick = onOpenKeypad,
            )
            InCallPillActionButton(
                icon = audioIcon,
                label = audioLabel,
                active = audioHighlighted,
                enabled = true,
                onClick = onAudioClick,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            InCallPillActionButton(
                icon = if (isHolding) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                label = stringResource(if (isHolding) R.string.incall_unhold else R.string.incall_hold),
                active = isHolding,
                enabled = call.canHold || isHolding,
                onClick = onToggleHold,
            )
            InCallPillActionButton(
                icon = Icons.Rounded.AddIcCall,
                label = stringResource(R.string.incall_add_call),
                active = false,
                enabled = state.canAddCall,
                onClick = onAddCall,
            )
            InCallPillActionButton(
                icon = sixthIcon,
                label = sixthLabel,
                active = false,
                enabled = true,
                onClick = onSwapOrMergeOrContacts,
            )
        }
    }
}

@Composable
private fun InCallPillActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val corner by animateDpAsState(
        targetValue = if (active) 20.dp else 34.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 460f),
        label = "incall_btn_corner",
    )
    val bg = when {
        active -> MaterialTheme.colorScheme.secondaryContainer
        else -> AviumDialerColors.InCallButtonSurface
    }
    val fg = when {
        active -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> AviumDialerColors.InCallButtonContent
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(86.dp),
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(corner))
                .background(if (enabled) bg else bg.copy(alpha = 0.4f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) fg else fg.copy(alpha = 0.4f),
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InCallDtmfSection(
    typedDigits: String,
    onDigit: (Char) -> Unit,
    onHide: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = typedDigits.ifEmpty { " " },
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFeatureSettings = "tnum",
                    letterSpacing = 2.sp,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onHide,
                shape = RoundedCornerShape(18.dp),
                color = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.incall_hide_keypad),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IN_CALL_DTMF_ROWS.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { (digit, letters) ->
                        MorphingDialpadKey(
                            digit = digit,
                            letters = letters,
                            onPress = { onDigit(digit.first()) },
                            modifier = Modifier.weight(1f),
                            height = 54.dp,
                            containerColor = AviumDialerColors.InCallButtonSurface,
                            contentColor = Color.White,
                            subLabelColor = Color.White.copy(alpha = 0.65f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioRouteRow(
    endpoint: AudioEndpointUi,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val icon = when (endpoint.type) {
        AudioEndpointType.SPEAKER -> Icons.Rounded.VolumeUp
        AudioEndpointType.BLUETOOTH -> Icons.Rounded.Bluetooth
        AudioEndpointType.WIRED_HEADSET -> Icons.Rounded.Headphones
        else -> Icons.Rounded.PhoneInTalk
    }
    val label = endpoint.name.takeIf { it.isNotBlank() } ?: when (endpoint.type) {
        AudioEndpointType.EARPIECE -> stringResource(R.string.audio_route_earpiece)
        AudioEndpointType.SPEAKER -> stringResource(R.string.audio_route_speaker)
        AudioEndpointType.WIRED_HEADSET -> stringResource(R.string.audio_route_wired)
        AudioEndpointType.BLUETOOTH -> stringResource(R.string.audio_route_bluetooth)
        else -> stringResource(R.string.audio_route_streaming)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

private fun dtmfToneFor(ch: Char): Int = when (ch) {
    '0' -> ToneGenerator.TONE_DTMF_0
    '1' -> ToneGenerator.TONE_DTMF_1
    '2' -> ToneGenerator.TONE_DTMF_2
    '3' -> ToneGenerator.TONE_DTMF_3
    '4' -> ToneGenerator.TONE_DTMF_4
    '5' -> ToneGenerator.TONE_DTMF_5
    '6' -> ToneGenerator.TONE_DTMF_6
    '7' -> ToneGenerator.TONE_DTMF_7
    '8' -> ToneGenerator.TONE_DTMF_8
    '9' -> ToneGenerator.TONE_DTMF_9
    '*' -> ToneGenerator.TONE_DTMF_S
    '#' -> ToneGenerator.TONE_DTMF_P
    else -> ToneGenerator.TONE_DTMF_0
}
