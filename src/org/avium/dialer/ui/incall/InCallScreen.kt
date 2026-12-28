package org.avium.dialer.ui.incall

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.telecom.PhoneAccountHandle
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.avium.dialer.R
import org.avium.dialer.data.DialerPreferences
import org.avium.dialer.telecom.AudioEndpointType
import org.avium.dialer.telecom.AudioEndpointUi
import org.avium.dialer.telecom.CallInfo
import org.avium.dialer.telecom.ConferenceParticipant
import org.avium.dialer.telecom.CallManager
import org.avium.dialer.telecom.CallStatus
import org.avium.dialer.telecom.InCallUiState
import org.avium.dialer.telecom.PendingPhoneAccountSelection
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface
import org.avium.dialer.ui.components.MorphingDialpadKey
import org.avium.dialer.ui.components.md3eSegmentedShape
import org.avium.dialer.ui.components.SimSlotIcon
import org.avium.dialer.ui.theme.simSlotAccent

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
    showDialpadSignal: Int = 0,
    onAddCallClick: () -> Unit,
    onToggleRecordingClick: () -> Unit = {},
    onRequestVideoClick: () -> Unit = {},
    onAnswerAsVideoClick: (String) -> Unit = {},
    onAcceptVideoUpgrade: (String) -> Unit = {},
    onDismissDisconnectError: () -> Unit = {},
    onOpenNetworkSettings: () -> Unit = {},
) {
    val call = state.primaryCall
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val screenHeightDp = configuration.screenHeightDp
    val isNarrowWidth = screenWidthDp < 360
    val isWideWidth = screenWidthDp >= 600
    val compactHeight = screenHeightDp < 580
    val veryShortHeight = screenHeightDp < 440
    var showKeypad by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showQuickReplySheet by remember { mutableStateOf(false) }
    var showConferenceSheet by remember { mutableStateOf(false) }

    LaunchedEffect(showDialpadSignal) {
        if (showDialpadSignal > 0 && call?.status != CallStatus.RINGING) {
            showKeypad = true
        }
    }

    BackHandler(enabled = showKeypad) {
        showKeypad = false
    }

    LaunchedEffect(call?.status) {
        if (call?.status == CallStatus.RINGING || call?.status == CallStatus.SELECT_PHONE_ACCOUNT) {
            showKeypad = false
        }
    }

    // Live ticking chronometer for active call duration and live call recording timer
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(call?.status, call?.connectTimeMillis, state.isRecording) {
        if ((call?.status == CallStatus.ACTIVE && call.connectTimeMillis > 0L) || state.isRecording) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val cs = MaterialTheme.colorScheme
    val bgBrush = remember(cs.surfaceContainer, cs.surfaceContainerLow, cs.surfaceContainerLowest) {
        Brush.verticalGradient(
            colors = listOf(
                cs.surfaceContainer,
                cs.surfaceContainerLow,
                cs.surfaceContainerLowest,
            ),
        )
    }

    val isShowingCrbt = call != null && call.isShowingVideoCrbt
    val isActiveVideoMode = call != null && call.isActiveFullVideoCall
    var showVideoOverlayControls by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush),
    ) {
        if (isShowingCrbt && call != null) {
            key(call.id) {
                VideoCrbtContent(
                    call = call,
                    state = state,
                    showFirstTimeTip = state.showFirstTimeCrbtTip,
                    onDismissFirstTimeTip = { CallManager.dismissFirstTimeCrbtTip(keepEnabled = true) },
                    onAnswerAudio = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        CallManager.answer(call.id)
                    },
                    onDecline = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        CallManager.reject(call.id)
                    },
                    onQuickReply = { showQuickReplySheet = true },
                    onToggleMute = { CallManager.toggleMute() },
                    onAudioClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (hasExternalAudioRoute(state)) {
                            showAudioSheet = true
                        } else {
                            CallManager.toggleSpeaker()
                        }
                    },
                    onHideCrbt = { CallManager.dismissVideoCrbt(call.id, disablePermanently = false) },
                    onDisableCrbtForever = { CallManager.dismissVideoCrbt(call.id, disablePermanently = true) },
                    onHangUp = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        CallManager.disconnect(call.id)
                    },
                )
            }
        } else if (isActiveVideoMode && call != null) {
            key(call.id) {
                VideoCallOverlayContent(
                    call = call,
                    state = state,
                    nowMillis = nowMillis,
                    showControls = showVideoOverlayControls,
                    onToggleControls = { showVideoOverlayControls = !showVideoOverlayControls },
                    onToggleMute = { CallManager.toggleMute() },
                    onToggleRecording = onToggleRecordingClick,
                    onSwitchCamera = { CallManager.switchVideoCamera(call.id) },
                    onToggleCamera = { CallManager.toggleCameraPause(call.id) },
                    onDowngradeToAudio = { CallManager.downgradeToAudio(call.id) },
                    onAudioClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (hasExternalAudioRoute(state)) {
                            showAudioSheet = true
                        } else {
                            CallManager.toggleSpeaker()
                        }
                    },
                    onHangUp = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        CallManager.disconnect(call.id)
                    },
                )
            }
        } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .then(
                    if (screenHeightDp < 360) Modifier.verticalScroll(rememberScrollState()) else Modifier,
                )
                .padding(
                    horizontal = when {
                        isNarrowWidth -> 14.dp
                        isWideWidth -> 28.dp
                        else -> 20.dp
                    },
                    vertical = if (compactHeight) 8.dp else 16.dp,
                ),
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
                    modifier = Modifier.widthIn(max = 520.dp),
                )
                Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 14.dp))
            } else {
                Spacer(modifier = Modifier.height(if (compactHeight) 4.dp else 12.dp))
            }

            // Caller Identity & Pulsing Avatar Halo
            if (call != null) {
                CallerHeaderSection(
                    call = call,
                    nowMillis = nowMillis,
                    compact = showKeypad || veryShortHeight,
                    compactHeight = compactHeight,
                    onManageConference = if (call.isConference && call.conferenceParticipants.isNotEmpty()) {
                        { showConferenceSheet = true }
                    } else {
                        null
                    },
                    modifier = Modifier.widthIn(max = 520.dp),
                )
            }

            if (screenHeightDp < 360) {
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            // Subtle indicator when carrier Video CRBT is suppressed
            if (call != null && call.isVideoCrbt && !call.isVideoCrbtAllowed) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    contentColor = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.padding(bottom = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideocamOff,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.crbt_suppressed_badge),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            // Live Call Recording Pill Indicator
            if (state.isRecording && state.recordingStartMillis > 0L) {
                val recElapsed = (nowMillis - state.recordingStartMillis).coerceAtLeast(0L)
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = cs.errorContainer.copy(alpha = 0.85f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        cs.error.copy(alpha = 0.65f),
                    ),
                    modifier = Modifier.padding(bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FiberManualRecord,
                            contentDescription = null,
                            tint = cs.error,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "${stringResource(R.string.incall_recording_active)} ${CallFormatting.formatChronometer(recElapsed)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = cs.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Controls Area: Ringing vs Active / Keypad
            if (call != null) {
                if (call.status == CallStatus.RINGING) {
                    IncomingCallControls(
                        isVideoCall = call.isVideoCall && !call.isVideoCrbt,
                        compactHeight = compactHeight,
                        onAnswerAudio = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            CallManager.answer(call.id)
                        },
                        onAnswerVideo = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAnswerAsVideoClick(call.id)
                        },
                        onDecline = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            CallManager.reject(call.id)
                        },
                        onQuickReply = { showQuickReplySheet = true },
                        modifier = Modifier.widthIn(max = 520.dp),
                    )
                } else {
                    AnimatedContent(
                        targetState = showKeypad,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                        label = "incall_controls_or_keypad",
                    ) { keypadVisible ->
                        if (keypadVisible) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                InCallDtmfSection(
                                    typedDigits = state.dtmfTyped,
                                    compactHeight = compactHeight,
                                    veryShortHeight = veryShortHeight,
                                    isNarrowWidth = isNarrowWidth,
                                    onDigit = { ch ->
                                        // Telecom plays local DTMF automatically when allow_local_dtmf_tones is true.
                                        CallManager.playDtmf(ch)
                                    },
                                    onHide = { showKeypad = false },
                                    modifier = Modifier.widthIn(max = 460.dp),
                                )
                            }
                        } else {
                            ActiveCallActionGrid(
                                call = call,
                                state = state,
                                nowMillis = nowMillis,
                                compactHeight = compactHeight,
                                isNarrowWidth = isNarrowWidth,
                                onToggleMute = { CallManager.toggleMute() },
                                onOpenKeypad = { showKeypad = true },
                                onAudioClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (hasExternalAudioRoute(state)) {
                                        showAudioSheet = true
                                    } else {
                                        CallManager.toggleSpeaker()
                                    }
                                },
                                onToggleRecord = onToggleRecordingClick,
                                onRequestVideo = onRequestVideoClick,
                                onToggleHoldOrSwapOrMerge = {
                                    when {
                                        state.secondaryCall != null && call.canMerge ->
                                            CallManager.mergeConference()
                                        state.secondaryCall != null ->
                                            CallManager.swapCalls()
                                        else -> CallManager.toggleHold(call.id)
                                    }
                                },
                                onAddCall = onAddCallClick,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(if (compactHeight) 12.dp else 22.dp))

                    // Expressive Large Rounded Red Hang Up Pill (responsive height on short screens)
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            CallManager.disconnect(call.id)
                        },
                        shape = RoundedCornerShape(34.dp),
                        color = cs.error,
                        contentColor = cs.onError,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .width(if (isNarrowWidth) 116.dp else 132.dp)
                            .height(if (compactHeight) 52.dp else 64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = stringResource(R.string.incall_hang_up),
                                modifier = Modifier.size(if (compactHeight) 26.dp else 30.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(if (compactHeight) 4.dp else 10.dp))
                }
            }
        }
        }

        // Transient floating status banner (recording started/saved, video request status, etc.)
        AnimatedVisibility(
            visible = !state.statusBannerMessage.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.displayCutout.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ),
                )
                .padding(top = 12.dp, start = 24.dp, end = 24.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White,
                shadowElevation = 6.dp,
            ) {
                Text(
                    text = state.statusBannerMessage.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    // Conference Participants Management Bottom Sheet (Pixel Phone style)
    if (showConferenceSheet) {
        val participants = call?.conferenceParticipants.orEmpty()
        if (participants.isEmpty()) {
            showConferenceSheet = false
        } else {
            val confSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showConferenceSheet = false },
                sheetState = confSheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.conference_manage_title, participants.size),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    participants.forEach { participant ->
                        ConferenceParticipantRow(
                            participant = participant,
                            onSeparate = {
                                CallManager.separateConferenceChild(participant.id)
                                showConferenceSheet = false
                            },
                            onDisconnect = {
                                CallManager.disconnectConferenceChild(participant.id)
                            },
                        )
                    }
                }
            }
        }
    }

    // Enhanced Multi-Device Audio Route Picker Bottom Sheet
    if (showAudioSheet) {
        val audioSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAudioSheet = false },
            sheetState = audioSheetState,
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
                        .padding(horizontal = if (isNarrowWidth) 14.dp else 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.audio_route_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (state.availableEndpoints.size > 2) {
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = state.availableEndpoints.size.toString(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { showAudioSheet = false },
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
                    state.availableEndpoints.forEachIndexed { idx, endpoint ->
                        val selected = endpoint.id == state.currentEndpoint.id ||
                            (endpoint.bluetoothAddress != null &&
                                endpoint.bluetoothAddress == state.currentEndpoint.bluetoothAddress) ||
                            (endpoint.type != AudioEndpointType.BLUETOOTH &&
                                endpoint.type == state.currentEndpoint.type)
                        AudioRouteRow(
                            endpoint = endpoint,
                            index = idx,
                            groupSize = state.availableEndpoints.size,
                            selected = selected,
                            isNarrow = isNarrowWidth,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CallManager.selectAudioEndpoint(endpoint)
                                showAudioSheet = false
                            },
                        )
                    }
                }
            }
        }
    }

    // Quick Reject with SMS Sheet (MD3E segmented presets + custom reply input)
    if (showQuickReplySheet && call != null) {
        val replies = remember(showQuickReplySheet) {
            DialerPreferences.getQuickReplyMessages(context)
        }
        var customReply by remember(showQuickReplySheet) { mutableStateOf("") }
        val focusManager = LocalFocusManager.current
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        var wasImeVisible by remember { mutableStateOf(false) }
        LaunchedEffect(imeVisible) {
            if (wasImeVisible && !imeVisible) {
                focusManager.clearFocus(force = true)
            }
            wasImeVisible = imeVisible
        }

        fun sendRejectReply(message: String) {
            val trimmed = message.trim()
            if (trimmed.isEmpty()) return
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            showQuickReplySheet = false
            CallManager.reject(call.id, trimmed)
            Toast.makeText(context, R.string.quick_reply_sent_toast, Toast.LENGTH_SHORT).show()
        }

        val quickReplySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQuickReplySheet = false },
            sheetState = quickReplySheetState,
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
                        .imePadding()
                        .padding(horizontal = if (isNarrowWidth) 14.dp else 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.quick_reply_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { showQuickReplySheet = false },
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

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        replies.forEachIndexed { idx, reply ->
                            ExpressiveSegmentedItemSurface(
                                index = idx,
                                count = replies.size,
                                onClick = { sendRejectReply(reply) },
                                containerColor = MaterialTheme.colorScheme.surfaceBright,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = reply,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = stringResource(R.string.quick_reply_send),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = customReply,
                            onValueChange = { customReply = it.take(120) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.quick_reply_custom_hint),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = { sendRejectReply(customReply) },
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            onClick = { sendRejectReply(customReply) },
                            enabled = customReply.isNotBlank(),
                            shape = CircleShape,
                            color = if (customReply.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (customReply.isNotBlank()) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = stringResource(R.string.quick_reply_send),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Dual-SIM Account Selection Dialog (STATE_SELECT_PHONE_ACCOUNT)
    val accountSelection = state.pendingPhoneAccountSelection
    if (accountSelection != null) {
        InCallPhoneAccountDialog(
            selection = accountSelection,
            onSelect = { handle, setDefault ->
                CallManager.selectPhoneAccount(accountSelection.callId, handle, setDefault)
            },
            onCancel = {
                CallManager.cancelPhoneAccountSelection(accountSelection.callId)
            },
        )
    }

    // Post-Dial Wait Dialog
    val postDial = state.postDialPrompt
    if (postDial != null) {
        AlertDialog(
            onDismissRequest = { CallManager.respondPostDial(false) },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.post_dial_title)) },
            text = {
                Text(stringResource(R.string.post_dial_message, postDial.remainingDigits))
            },
            confirmButton = {
                Button(onClick = { CallManager.respondPostDial(true) }) {
                    Text(stringResource(R.string.post_dial_send))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { CallManager.respondPostDial(false) }) {
                    Text(stringResource(R.string.post_dial_cancel))
                }
            },
        )
    }

    // Incoming Video Call Upgrade Request Dialog
    val videoUpgrade = state.pendingVideoUpgradeRequest
    if (videoUpgrade != null) {
        AlertDialog(
            onDismissRequest = { CallManager.respondVideoUpgrade(videoUpgrade.callId, false) },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.video_upgrade_request_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.video_upgrade_request_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(onClick = { onAcceptVideoUpgrade(videoUpgrade.callId) }) {
                    Text(stringResource(R.string.video_upgrade_accept))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { CallManager.respondVideoUpgrade(videoUpgrade.callId, false) }) {
                    Text(stringResource(R.string.video_upgrade_decline))
                }
            },
        )
    }

    // Call Failure / No-Signal / No-IMS Explanation Dialog (blocks auto-dismiss until user acknowledges)
    val disconnectError = state.pendingDisconnectError
    if (disconnectError != null) {
        AlertDialog(
            onDismissRequest = onDismissDisconnectError,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    text = disconnectError.title,
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = disconnectError.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(onClick = onDismissDisconnectError) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = if (disconnectError.showNetworkSettings) {
                {
                    OutlinedButton(onClick = onOpenNetworkSettings) {
                        Text(stringResource(R.string.incall_error_open_network_settings))
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun InCallPhoneAccountDialog(
    selection: PendingPhoneAccountSelection,
    onSelect: (PhoneAccountHandle, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var rememberDefault by remember(selection.callId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = stringResource(R.string.choose_sim_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (selection.number.isNotBlank()) {
                    Text(
                        text = selection.number,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                selection.options.forEachIndexed { idx, sim ->
                    Surface(
                        onClick = { onSelect(sim.handle, rememberDefault) },
                        shape = md3eSegmentedShape(idx, selection.options.size),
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
                            Icon(
                                imageVector = Icons.Rounded.SimCard,
                                contentDescription = null,
                                tint = sim.accentColor?.let { Color(it) }
                                    ?: MaterialTheme.colorScheme.simSlotAccent(sim.slotIndex),
                            )
                            Column {
                                Text(
                                    text = sim.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.sim_slot_label, sim.slotIndex),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberDefault = !rememberDefault }
                        .padding(top = 4.dp),
                ) {
                    Checkbox(
                        checked = rememberDefault,
                        onCheckedChange = { rememberDefault = it },
                    )
                    Text(
                        text = stringResource(R.string.incall_select_sim_remember),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(onClick = onCancel) {
                Text(stringResource(R.string.post_dial_cancel))
            }
        },
    )
}

@Composable
private fun SecondaryCallBanner(
    secondary: CallInfo,
    primaryIsRinging: Boolean,
    canMerge: Boolean,
    onSwap: () -> Unit,
    onMerge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val secondaryStatusRes = when (secondary.status) {
        CallStatus.RINGING -> R.string.incall_state_ringing
        CallStatus.SELECT_PHONE_ACCOUNT -> R.string.incall_state_select_account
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
        modifier = modifier.fillMaxWidth(),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
    compactHeight: Boolean = false,
    onManageConference: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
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
        CallStatus.SELECT_PHONE_ACCOUNT -> stringResource(R.string.incall_state_select_account)
        CallStatus.DIALING, CallStatus.NEW -> stringResource(R.string.incall_state_dialing)
        CallStatus.CONNECTING -> stringResource(R.string.incall_state_connecting)
        CallStatus.HOLDING -> stringResource(R.string.incall_state_holding)
        CallStatus.DISCONNECTING -> stringResource(R.string.incall_state_disconnecting)
        CallStatus.DISCONNECTED -> call.disconnectCauseLabel?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.incall_state_disconnected)
        CallStatus.ACTIVE -> {
            if (call.connectTimeMillis > 0L) {
                CallFormatting.formatChronometer(nowMillis - call.connectTimeMillis)
            } else {
                stringResource(R.string.notif_text_active)
            }
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary

    val haloBoxSize = if (compactHeight) 88.dp else 134.dp
    val ringSize = if (compactHeight) 74.dp else 110.dp
    val avatarSize = if (compactHeight) 64.dp else 98.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (!compact) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(haloBoxSize),
            ) {
                if (isPulsing) {
                    Box(
                        modifier = Modifier
                            .size(ringSize)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .border(2.5.dp, primaryColor.copy(alpha = pulseAlpha), CircleShape),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(ringSize)
                        .clip(CircleShape)
                        .border(2.dp, primaryColor.copy(alpha = 0.78f), CircleShape)
                        .padding(5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ContactAvatar(
                        name = call.displayName,
                        photoUri = call.photoUri,
                        size = avatarSize,
                    )
                }
            }
            Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 16.dp))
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
            if (!call.geocodedLocation.isNullOrBlank()) add(call.geocodedLocation)
            if (call.isHdVoice) add(stringResource(R.string.incall_hd_badge))
            if (call.isWifiCall) add(stringResource(R.string.incall_wifi_badge))
        }
        if (subtitleParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitleParts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!call.callerIdLabel.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            val cidBg = when {
                call.callerIdIsRisk -> MaterialTheme.colorScheme.errorContainer
                call.callerIdIsVerified -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val cidFg = when {
                call.callerIdIsRisk -> MaterialTheme.colorScheme.onErrorContainer
                call.callerIdIsVerified -> MaterialTheme.colorScheme.onTertiaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
            val cidIcon = when {
                call.callerIdIsRisk -> Icons.Rounded.Warning
                call.callerIdIsVerified -> Icons.Rounded.VerifiedUser
                else -> Icons.Rounded.Label
            }
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = cidBg,
                contentColor = cidFg,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = cidIcon,
                        contentDescription = null,
                        tint = cidFg,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = call.callerIdLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 12.dp))

        // Status / Live Chronometer Pill + Active SIM Badge Pill
        val isActive = call.status == CallStatus.ACTIVE
        val isEnded = call.status == CallStatus.DISCONNECTED
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = when {
                    isActive -> MaterialTheme.colorScheme.primaryContainer
                    isEnded -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = when {
                        isActive -> MaterialTheme.colorScheme.onPrimaryContainer
                        isEnded -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            if (call.simSlotIndex != null || !call.simLabel.isNullOrBlank()) {
                val simColor = call.simAccentColor?.let { Color(it) }
                    ?: MaterialTheme.colorScheme.simSlotAccent(call.simSlotIndex)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        if (call.simSlotIndex != null) {
                            SimSlotIcon(
                                slotIndex = call.simSlotIndex,
                                tint = simColor,
                                digitColor = Color.White,
                                size = 16.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SimCard,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        if (!call.simLabel.isNullOrBlank()) {
                            Text(
                                text = call.simLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (onManageConference != null && !compact) {
            Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 10.dp))
            Surface(
                onClick = onManageConference,
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.conference_manage_button,
                            call.conferenceParticipants.size,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun IncomingCallControls(
    isVideoCall: Boolean,
    compactHeight: Boolean = false,
    onAnswerAudio: () -> Unit,
    onAnswerVideo: () -> Unit,
    onDecline: () -> Unit,
    onQuickReply: () -> Unit,
    modifier: Modifier = Modifier,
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
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = if (compactHeight) 8.dp else 18.dp),
    ) {
        if (isVideoCall) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                contentColor = Color.White,
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.incall_incoming_video_badge),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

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

        Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 26.dp))

        // Decline & Answer Expressive Pills (equal-weight responsive columns; never overflow narrow screens)
        val pillMaxWidth = if (isVideoCall) 96.dp else 132.dp
        val pillHeight = if (compactHeight) 56.dp else 68.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (isVideoCall) 10.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    onClick = onDecline,
                    shape = RoundedCornerShape(34.dp),
                    color = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .widthIn(max = pillMaxWidth)
                        .fillMaxWidth()
                        .height(pillHeight),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = stringResource(R.string.incall_decline),
                            modifier = Modifier.size(if (compactHeight) 26.dp else 30.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 8.dp))
                Text(
                    text = stringResource(R.string.incall_decline),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isVideoCall) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        onClick = onAnswerAudio,
                        shape = RoundedCornerShape(34.dp),
                        color = Color.White.copy(alpha = 0.20f),
                        contentColor = Color.White,
                        modifier = Modifier
                            .widthIn(max = pillMaxWidth)
                            .fillMaxWidth()
                            .height(pillHeight),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = stringResource(R.string.incall_answer_audio_only),
                                modifier = Modifier.size(if (compactHeight) 24.dp else 28.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 8.dp))
                    Text(
                        text = stringResource(R.string.incall_answer_audio_only),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    onClick = if (isVideoCall) onAnswerVideo else onAnswerAudio,
                    shape = RoundedCornerShape(34.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .scale(answerScale)
                        .widthIn(max = pillMaxWidth)
                        .fillMaxWidth()
                        .height(pillHeight),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            contentDescription = stringResource(
                                if (isVideoCall) R.string.incall_answer_video else R.string.incall_answer,
                            ),
                            modifier = Modifier.size(if (compactHeight) 26.dp else 30.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 8.dp))
                Text(
                    text = stringResource(
                        if (isVideoCall) R.string.incall_answer_video else R.string.incall_answer,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ActiveCallActionGrid(
    call: CallInfo,
    state: InCallUiState,
    nowMillis: Long,
    compactHeight: Boolean = false,
    isNarrowWidth: Boolean = false,
    onToggleMute: () -> Unit,
    onOpenKeypad: () -> Unit,
    onAudioClick: () -> Unit,
    onToggleRecord: () -> Unit,
    onRequestVideo: () -> Unit,
    onToggleHoldOrSwapOrMerge: () -> Unit,
    onAddCall: () -> Unit,
) {
    val isHolding = call.status == CallStatus.HOLDING
    val isActive = call.status == CallStatus.ACTIVE
    val hasExternalAudioDevice = hasExternalAudioRoute(state)
    val audioIcon = resolveAudioButtonIcon(state.currentEndpoint.type, hasExternalAudioDevice)
    val audioLabel = resolveAudioButtonLabel(state.currentEndpoint, hasExternalAudioDevice)
    val audioHighlighted = state.currentEndpoint.type != AudioEndpointType.EARPIECE

    val recordLabel = if (state.isRecording && state.recordingStartMillis > 0L) {
        CallFormatting.formatChronometer((nowMillis - state.recordingStartMillis).coerceAtLeast(0L))
    } else {
        stringResource(R.string.incall_record)
    }

    val sixthIcon: ImageVector
    val sixthLabel: String
    val sixthActive: Boolean
    val sixthEnabled: Boolean
    when {
        state.secondaryCall != null && call.canMerge -> {
            sixthIcon = Icons.Rounded.CallMerge
            sixthLabel = stringResource(R.string.incall_merge)
            sixthActive = false
            sixthEnabled = true
        }
        state.secondaryCall != null -> {
            sixthIcon = Icons.Rounded.SwapCalls
            sixthLabel = stringResource(R.string.incall_swap)
            sixthActive = false
            sixthEnabled = true
        }
        else -> {
            sixthIcon = if (isHolding) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
            sixthLabel = stringResource(if (isHolding) R.string.incall_unhold else R.string.incall_hold)
            sixthActive = isHolding
            sixthEnabled = call.canHold || isHolding
        }
    }

    val buttonSize = when {
        compactHeight -> 52.dp
        isNarrowWidth -> 58.dp
        else -> 66.dp
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 10.dp else 16.dp),
    ) {
        // Optional compact Add Call pill (keeps the main 2x3 action grid focused and removes Contacts)
        if (isActive && state.canAddCall) {
            Surface(
                onClick = onAddCall,
                shape = RoundedCornerShape(99.dp),
                color = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddIcCall,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.incall_add_call),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InCallPillActionButton(
                icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                label = stringResource(R.string.incall_mute),
                active = state.isMuted,
                enabled = call.canMute,
                buttonSize = buttonSize,
                modifier = Modifier.weight(1f),
                onClick = onToggleMute,
            )
            InCallPillActionButton(
                icon = Icons.Rounded.Dialpad,
                label = stringResource(R.string.incall_keypad),
                active = false,
                enabled = true,
                buttonSize = buttonSize,
                modifier = Modifier.weight(1f),
                onClick = onOpenKeypad,
            )
            InCallPillActionButton(
                icon = audioIcon,
                label = audioLabel,
                active = audioHighlighted,
                enabled = true,
                buttonSize = buttonSize,
                modifier = Modifier.weight(1f),
                onClick = onAudioClick,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InCallPillActionButton(
                icon = if (state.isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                label = recordLabel,
                active = state.isRecording,
                enabled = isActive || state.isRecording,
                dangerActive = state.isRecording,
                buttonSize = buttonSize,
                modifier = Modifier.weight(1f),
                onClick = onToggleRecord,
            )
            InCallPillActionButton(
                icon = Icons.Rounded.Videocam,
                label = stringResource(R.string.incall_video_call),
                active = call.isVideoCall,
                enabled = isActive && call.canUpgradeToVideo,
                buttonSize = buttonSize,
                modifier = Modifier.weight(1f),
                onClick = onRequestVideo,
            )
            InCallPillActionButton(
                icon = sixthIcon,
                label = sixthLabel,
                active = sixthActive,
                enabled = sixthEnabled,
                buttonSize = buttonSize,
                modifier = Modifier.weight(1f),
                onClick = onToggleHoldOrSwapOrMerge,
            )
        }
    }
}

@Composable
private fun VideoCallOverlayContent(
    call: CallInfo,
    state: InCallUiState,
    nowMillis: Long,
    showControls: Boolean,
    onToggleControls: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleRecording: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleCamera: () -> Unit,
    onDowngradeToAudio: () -> Unit,
    onAudioClick: () -> Unit,
    onHangUp: () -> Unit,
) {
    val tapInteraction = remember { MutableInteractionSource() }
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val screenHeightDp = configuration.screenHeightDp
    val isNarrowWidth = screenWidthDp < 360
    val compactHeight = screenHeightDp < 580
    val isLandscape = screenWidthDp > screenHeightDp
    val timerText = if (call.status == CallStatus.ACTIVE && call.connectTimeMillis > 0L) {
        CallFormatting.formatChronometer((nowMillis - call.connectTimeMillis).coerceAtLeast(0L))
    } else {
        stringResource(R.string.incall_state_connecting)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = tapInteraction, indication = null, onClick = onToggleControls),
    ) {
        // Full-screen Remote Video TextureView
        if (call.isRemoteVideoActive) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        var boundSurface: Surface? = null
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                boundSurface = Surface(st)
                                val p = CallManager.uiState.value.primaryCall
                                applyVideoAspectTransform(
                                    this@apply,
                                    w,
                                    h,
                                    p?.peerVideoWidth ?: 0,
                                    p?.peerVideoHeight ?: 0,
                                    centerCrop = true,
                                )
                                CallManager.attachDisplaySurface(call.id, boundSurface)
                            }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                val p = CallManager.uiState.value.primaryCall
                                applyVideoAspectTransform(
                                    this@apply,
                                    w,
                                    h,
                                    p?.peerVideoWidth ?: 0,
                                    p?.peerVideoHeight ?: 0,
                                    centerCrop = true,
                                )
                            }
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                CallManager.attachDisplaySurface(call.id, null)
                                boundSurface?.release()
                                boundSurface = null
                                return true
                            }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        }
                    }
                },
                update = { tv ->
                    applyVideoAspectTransform(
                        tv,
                        tv.width,
                        tv.height,
                        call.peerVideoWidth,
                        call.peerVideoHeight,
                        centerCrop = true,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ContactAvatar(
                    name = call.displayName,
                    photoUri = call.photoUri,
                    size = 112.dp,
                )
            }
        }

        // Top-right Floating Rounded PiP Self Preview
        if (call.isLocalVideoActive) {
            val pipWidth = when {
                compactHeight && isLandscape -> 128.dp
                compactHeight -> 84.dp
                else -> 108.dp
            }
            val pipHeight = when {
                compactHeight && isLandscape -> 84.dp
                compactHeight -> 118.dp
                else -> 156.dp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(
                        WindowInsets.statusBars.union(
                            WindowInsets.displayCutout.only(
                                WindowInsetsSides.Top + WindowInsetsSides.End,
                            ),
                        ),
                    )
                    .padding(
                        top = if (compactHeight) 56.dp else 68.dp,
                        end = if (isNarrowWidth) 12.dp else 16.dp,
                    )
                    .width(pipWidth)
                    .height(pipHeight)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            var previewSurface: Surface? = null
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    previewSurface = Surface(st)
                                    CallManager.attachPreviewSurface(call.id, previewSurface)
                                }
                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    CallManager.attachPreviewSurface(call.id, null)
                                    previewSurface?.release()
                                    previewSurface = null
                                    return true
                                }
                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Top Translucent Caller & Flip Camera Bar
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                    ),
                )
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.displayCutout.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ),
                )
                .padding(
                    horizontal = if (isNarrowWidth) 14.dp else 18.dp,
                    vertical = if (compactHeight) 8.dp else 12.dp,
                ),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = call.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = timerText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        if (state.isRecording && state.recordingStartMillis > 0L) {
                            val recText = CallFormatting.formatChronometer(
                                (nowMillis - state.recordingStartMillis).coerceAtLeast(0L),
                            )
                            Text(
                                text = "● $recText",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                if (call.isLocalVideoActive) {
                    Surface(
                        onClick = onSwitchCamera,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = stringResource(R.string.video_switch_camera),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
            }
        }

        // Bottom Floating Video Control Deck
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(
                        WindowInsets.displayCutout.only(
                            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                        ),
                    ),
                )
                .padding(
                    horizontal = if (isNarrowWidth) 12.dp else 16.dp,
                    vertical = if (compactHeight) 10.dp else 18.dp,
                ),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 10.dp else 16.dp),
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val rawBtnSize = when {
                        compactHeight -> 44.dp
                        maxWidth < 360.dp -> 46.dp
                        maxWidth < 400.dp -> 48.dp
                        else -> 54.dp
                    }
                    val maxSafeBtnSize = ((maxWidth - 16.dp) / 5f).coerceAtLeast(36.dp)
                    val btnSize = rawBtnSize.coerceAtMost(maxSafeBtnSize)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        InCallPillActionButton(
                            icon = if (call.isLocalVideoActive) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = stringResource(
                                if (call.isLocalVideoActive) R.string.video_camera_off else R.string.video_camera_on,
                            ),
                            active = !call.isLocalVideoActive,
                            enabled = true,
                            compact = true,
                            buttonSize = btnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleCamera,
                        )
                        InCallPillActionButton(
                            icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = stringResource(R.string.incall_mute),
                            active = state.isMuted,
                            enabled = call.canMute,
                            compact = true,
                            buttonSize = btnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleMute,
                        )
                        InCallPillActionButton(
                            icon = if (state.isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                            label = stringResource(R.string.incall_record),
                            active = state.isRecording,
                            enabled = call.status == CallStatus.ACTIVE || state.isRecording,
                            dangerActive = state.isRecording,
                            compact = true,
                            buttonSize = btnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleRecording,
                        )
                        InCallPillActionButton(
                            icon = Icons.Rounded.Call,
                            label = stringResource(R.string.video_switch_audio),
                            active = false,
                            enabled = true,
                            compact = true,
                            buttonSize = btnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onDowngradeToAudio,
                        )
                        val videoHasExternalAudio = hasExternalAudioRoute(state)
                        InCallPillActionButton(
                            icon = resolveAudioButtonIcon(state.currentEndpoint.type, videoHasExternalAudio),
                            label = resolveAudioButtonLabel(state.currentEndpoint, videoHasExternalAudio),
                            active = state.currentEndpoint.type != AudioEndpointType.EARPIECE,
                            enabled = true,
                            compact = true,
                            buttonSize = btnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onAudioClick,
                        )
                    }
                }

                Surface(
                    onClick = onHangUp,
                    shape = RoundedCornerShape(32.dp),
                    color = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .width(if (isNarrowWidth) 116.dp else 132.dp)
                        .height(if (compactHeight) 50.dp else 60.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = stringResource(R.string.incall_hang_up),
                            modifier = Modifier.size(if (compactHeight) 26.dp else 30.dp),
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun InCallPillActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    dangerActive: Boolean = false,
    compact: Boolean = false,
    buttonSize: Dp = if (compact) 52.dp else 66.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val corner by animateDpAsState(
        targetValue = if (active) (buttonSize * 0.30f).coerceAtLeast(12.dp) else (buttonSize / 2),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 460f),
        label = "incall_btn_corner",
    )
    val bg = when {
        dangerActive -> MaterialTheme.colorScheme.error
        active -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        dangerActive -> MaterialTheme.colorScheme.onError
        active -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconSize = when {
        buttonSize < 50.dp -> 22.dp
        buttonSize < 60.dp -> 24.dp
        else -> 26.dp
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
                .background(if (enabled) bg else bg.copy(alpha = 0.4f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) fg else fg.copy(alpha = 0.4f),
                modifier = Modifier.size(iconSize),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            color = if (enabled) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InCallDtmfSection(
    typedDigits: String,
    compactHeight: Boolean = false,
    veryShortHeight: Boolean = false,
    isNarrowWidth: Boolean = false,
    onDigit: (Char) -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyHeight = when {
        veryShortHeight -> 42.dp
        compactHeight -> 46.dp
        else -> 54.dp
    }
    val dtmfScrollState = rememberScrollState()
    LaunchedEffect(typedDigits) {
        dtmfScrollState.animateScrollTo(dtmfScrollState.maxValue)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
                    .horizontalScroll(dtmfScrollState),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = typedDigits.ifEmpty { " " },
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFeatureSettings = "tnum",
                        letterSpacing = 2.sp,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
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

        Column(verticalArrangement = Arrangement.spacedBy(if (compactHeight) 6.dp else 10.dp)) {
            IN_CALL_DTMF_ROWS.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isNarrowWidth) 8.dp else 12.dp),
                ) {
                    row.forEach { (digit, letters) ->
                        MorphingDialpadKey(
                            digit = digit,
                            letters = letters,
                            onPress = { onDigit(digit.first()) },
                            modifier = Modifier.weight(1f),
                            height = keyHeight,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            subLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun hasExternalAudioRoute(state: InCallUiState): Boolean =
    state.availableEndpoints.size > 2 ||
        state.availableEndpoints.any {
            it.type == AudioEndpointType.BLUETOOTH || it.type == AudioEndpointType.WIRED_HEADSET
        }

private fun resolveAudioButtonIcon(
    currentType: AudioEndpointType,
    hasExternalAudioDevice: Boolean,
): ImageVector = when (currentType) {
    AudioEndpointType.SPEAKER -> Icons.Rounded.VolumeUp
    AudioEndpointType.BLUETOOTH -> Icons.Rounded.BluetoothAudio
    AudioEndpointType.WIRED_HEADSET -> Icons.Rounded.Headphones
    AudioEndpointType.EARPIECE -> if (hasExternalAudioDevice) {
        Icons.Rounded.Smartphone
    } else {
        Icons.Rounded.VolumeUp
    }
    else -> if (hasExternalAudioDevice) Icons.Rounded.Smartphone else Icons.Rounded.VolumeUp
}

@Composable
private fun resolveAudioButtonLabel(
    currentEndpoint: AudioEndpointUi,
    hasExternalAudioDevice: Boolean,
): String = when {
    hasExternalAudioDevice -> when (currentEndpoint.type) {
        AudioEndpointType.BLUETOOTH -> currentEndpoint.name.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.audio_route_bluetooth)
        AudioEndpointType.SPEAKER -> stringResource(R.string.incall_speaker)
        AudioEndpointType.WIRED_HEADSET -> stringResource(R.string.audio_route_wired)
        AudioEndpointType.EARPIECE -> stringResource(R.string.audio_route_earpiece)
        else -> stringResource(R.string.incall_audio)
    }
    else -> stringResource(R.string.incall_speaker)
}

@Composable
private fun AudioRouteRow(
    endpoint: AudioEndpointUi,
    index: Int,
    groupSize: Int,
    selected: Boolean,
    isNarrow: Boolean = false,
    onClick: () -> Unit,
) {
    val icon = when (endpoint.type) {
        AudioEndpointType.SPEAKER -> Icons.Rounded.VolumeUp
        AudioEndpointType.BLUETOOTH -> Icons.Rounded.BluetoothAudio
        AudioEndpointType.WIRED_HEADSET -> Icons.Rounded.Headphones
        else -> Icons.Rounded.Smartphone
    }
    val hasFriendlyBtName = endpoint.type == AudioEndpointType.BLUETOOTH && endpoint.name.isNotBlank()
    val label = when (endpoint.type) {
        AudioEndpointType.BLUETOOTH -> endpoint.name.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.audio_route_bluetooth)
        AudioEndpointType.EARPIECE -> stringResource(R.string.audio_route_earpiece)
        AudioEndpointType.SPEAKER -> stringResource(R.string.audio_route_speaker)
        AudioEndpointType.WIRED_HEADSET -> endpoint.name.takeIf {
            it.isNotBlank() && !it.equals("Wired Headset", ignoreCase = true)
        } ?: stringResource(R.string.audio_route_wired)
        else -> endpoint.name.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.audio_route_streaming)
    }
    val subtitle = when {
        hasFriendlyBtName && selected ->
            "${stringResource(R.string.audio_route_bluetooth_connected)} · ${stringResource(R.string.audio_route_active_badge)}"
        hasFriendlyBtName -> stringResource(R.string.audio_route_bluetooth_connected)
        selected -> stringResource(R.string.audio_route_active_badge)
        else -> null
    }

    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        onClick = onClick,
        hapticEnabled = false,
        containerColor = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceBright
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (isNarrow) 12.dp else 16.dp,
                    vertical = if (isNarrow) 11.dp else 13.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 10.dp else 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (isNarrow) 34.dp else 38.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(if (isNarrow) 18.dp else 20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.80f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.audio_route_active_badge),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ConferenceParticipantRow(
    participant: ConferenceParticipant,
    onSeparate: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            ContactAvatar(
                name = participant.displayName,
                photoUri = participant.photoUri,
                size = 42.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = participant.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (participant.number.isNotBlank() && participant.number != participant.displayName) {
                    Text(
                        text = participant.number,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (participant.canSeparate) {
                Surface(
                    onClick = onSeparate,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CallSplit,
                            contentDescription = stringResource(R.string.conference_separate),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
            }
            if (participant.canDisconnect) {
                Surface(
                    onClick = onDisconnect,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = stringResource(R.string.conference_disconnect_participant),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}


private fun applyVideoAspectTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    centerCrop: Boolean,
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
        textureView.setTransform(null)
        return
    }
    val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (centerCrop) {
        if (videoAspect > viewAspect) {
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        }
    } else {
        if (videoAspect > viewAspect) {
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        } else {
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        }
    }
    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    textureView.setTransform(matrix)
}

@Composable
private fun VideoCrbtContent(
    call: CallInfo,
    state: InCallUiState,
    showFirstTimeTip: Boolean,
    onDismissFirstTimeTip: () -> Unit,
    onAnswerAudio: () -> Unit,
    onDecline: () -> Unit,
    onQuickReply: () -> Unit,
    onToggleMute: () -> Unit,
    onAudioClick: () -> Unit,
    onHideCrbt: () -> Unit,
    onDisableCrbtForever: () -> Unit,
    onHangUp: () -> Unit,
) {
    var showDisableMenu by remember { mutableStateOf(false) }
    var showFirstTimeDisableConfirm by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val isNarrowWidth = configuration.screenWidthDp < 360
    val compactHeight = configuration.screenHeightDp < 580
    val isIncoming = call.status == CallStatus.RINGING

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Full-screen Carrier Video CRBT TextureView (RX-only early media, no local camera!)
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    var boundSurface: Surface? = null
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            boundSurface = Surface(st)
                            val p = CallManager.uiState.value.primaryCall
                            applyVideoAspectTransform(
                                this@apply,
                                w,
                                h,
                                p?.peerVideoWidth ?: 0,
                                p?.peerVideoHeight ?: 0,
                                centerCrop = true,
                            )
                            CallManager.attachDisplaySurface(call.id, boundSurface)
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            val p = CallManager.uiState.value.primaryCall
                            applyVideoAspectTransform(
                                this@apply,
                                w,
                                h,
                                p?.peerVideoWidth ?: 0,
                                p?.peerVideoHeight ?: 0,
                                centerCrop = true,
                            )
                        }
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            CallManager.attachDisplaySurface(call.id, null)
                            boundSurface?.release()
                            boundSurface = null
                            return true
                        }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            update = { tv ->
                applyVideoAspectTransform(
                    tv,
                    tv.width,
                    tv.height,
                    call.peerVideoWidth,
                    call.peerVideoHeight,
                    centerCrop = true,
                )
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Top Caller Identity, CRBT Badge & Non-Intrusive First-Time Tip Pill
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.74f), Color.Transparent),
                    ),
                )
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.displayCutout.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ),
                )
                .padding(
                    horizontal = if (isNarrowWidth) 14.dp else 20.dp,
                    vertical = if (compactHeight) 8.dp else 14.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(
                                if (isIncoming) R.string.crbt_incoming_badge else R.string.crbt_playing_badge,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isIncoming) {
                    Surface(
                        onClick = { showDisableMenu = true },
                        shape = RoundedCornerShape(99.dp),
                        color = Color.White.copy(alpha = 0.20f),
                        contentColor = Color.White,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideocamOff,
                                contentDescription = stringResource(R.string.crbt_close_action),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.crbt_close_action),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = call.displayName,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (call.number.isNotBlank() && call.number != call.displayName) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = call.number,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.8f),
                )
            }

            // First-time non-intrusive floating prompt pill (never blocks answering/hanging up!)
            AnimatedVisibility(
                visible = showFirstTimeTip,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    onClick = { showFirstTimeDisableConfirm = true },
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f),
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .padding(top = if (compactHeight) 8.dp else 14.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideocamOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.crbt_first_time_tip_banner),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            onClick = onDismissFirstTimeTip,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.12f),
                            modifier = Modifier.size(26.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "×",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Controls: Incoming Ringing (Answer/Decline/QuickReply unaffected) vs Outgoing Dialing
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                    ),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(
                        WindowInsets.displayCutout.only(
                            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                        ),
                    ),
                )
                .padding(
                    horizontal = if (isNarrowWidth) 14.dp else 20.dp,
                    vertical = if (compactHeight) 10.dp else 20.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 18.dp),
            ) {
                if (isIncoming) {
                    IncomingCallControls(
                        isVideoCall = false,
                        compactHeight = compactHeight,
                        onAnswerAudio = onAnswerAudio,
                        onAnswerVideo = onAnswerAudio,
                        onDecline = onDecline,
                        onQuickReply = onQuickReply,
                    )
                } else {
                    val crbtBtnSize = when {
                        compactHeight -> 52.dp
                        isNarrowWidth -> 58.dp
                        else -> 66.dp
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InCallPillActionButton(
                            icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = stringResource(R.string.incall_mute),
                            active = state.isMuted,
                            enabled = call.canMute,
                            buttonSize = crbtBtnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleMute,
                        )
                        val crbtHasExternalAudio = hasExternalAudioRoute(state)
                        InCallPillActionButton(
                            icon = resolveAudioButtonIcon(state.currentEndpoint.type, crbtHasExternalAudio),
                            label = resolveAudioButtonLabel(state.currentEndpoint, crbtHasExternalAudio),
                            active = state.currentEndpoint.type != AudioEndpointType.EARPIECE,
                            enabled = true,
                            buttonSize = crbtBtnSize,
                            modifier = Modifier.weight(1f),
                            onClick = onAudioClick,
                        )
                        InCallPillActionButton(
                            icon = Icons.Rounded.VideocamOff,
                            label = stringResource(R.string.crbt_close_action),
                            active = false,
                            enabled = true,
                            buttonSize = crbtBtnSize,
                            modifier = Modifier.weight(1f),
                            onClick = { showDisableMenu = true },
                        )
                    }

                    Surface(
                        onClick = onHangUp,
                        shape = RoundedCornerShape(32.dp),
                        color = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .width(if (isNarrowWidth) 116.dp else 132.dp)
                            .height(if (compactHeight) 52.dp else 62.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = stringResource(R.string.incall_hang_up),
                                modifier = Modifier.size(if (compactHeight) 26.dp else 30.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // Dialog opened when user taps the first-time non-intrusive CRBT tip pill
    if (showFirstTimeDisableConfirm) {
        AlertDialog(
            onDismissRequest = {
                showFirstTimeDisableConfirm = false
                onDismissFirstTimeTip()
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.VideocamOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = { Text(stringResource(R.string.crbt_first_time_dialog_title)) },
            text = { Text(stringResource(R.string.crbt_first_time_dialog_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showFirstTimeDisableConfirm = false
                        onDisableCrbtForever()
                    },
                ) {
                    Text(stringResource(R.string.crbt_first_time_turn_off))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showFirstTimeDisableConfirm = false
                        onDismissFirstTimeTip()
                    },
                ) {
                    Text(stringResource(R.string.crbt_first_time_keep))
                }
            },
        )
    }

    if (showDisableMenu) {
        AlertDialog(
            onDismissRequest = { showDisableMenu = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.VideocamOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = { Text(stringResource(R.string.crbt_close_dialog_title)) },
            text = { Text(stringResource(R.string.crbt_close_dialog_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDisableMenu = false
                        onDisableCrbtForever()
                    },
                ) {
                    Text(stringResource(R.string.crbt_disable_always))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showDisableMenu = false
                        onHideCrbt()
                    },
                ) {
                    Text(stringResource(R.string.crbt_hide_this_time))
                }
            },
        )
    }
}
