package org.avium.dialer.telecom

import android.telecom.CallEndpoint
import android.telecom.PhoneAccountHandle
import android.telecom.VideoProfile

enum class CallStatus {
    NEW,
    SELECT_PHONE_ACCOUNT,
    DIALING,
    CONNECTING,
    RINGING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED,
}

enum class AudioEndpointType {
    EARPIECE,
    SPEAKER,
    WIRED_HEADSET,
    BLUETOOTH,
    STREAMING,
    UNKNOWN,
}

data class AudioEndpointUi(
    val id: String,
    val name: String,
    val type: AudioEndpointType,
    val callEndpoint: CallEndpoint? = null,
    val legacyRouteMask: Int = 0,
    val bluetoothAddress: String? = null,
)

data class InCallSimOption(
    val handle: PhoneAccountHandle,
    val label: String,
    val slotIndex: Int,
    val accentColor: Int? = null,
)

data class PendingPhoneAccountSelection(
    val callId: String,
    val number: String,
    val options: List<InCallSimOption>,
)

data class PendingVideoUpgradeRequest(
    val callId: String,
    val requestedVideoState: Int,
)

data class ConferenceParticipant(
    val id: String,
    val displayName: String,
    val number: String,
    val photoUri: String? = null,
    val canSeparate: Boolean = false,
    val canDisconnect: Boolean = true,
)

data class CallInfo(
    val id: String,
    val number: String,
    val displayName: String,
    val photoUri: String? = null,
    val status: CallStatus = CallStatus.NEW,
    val connectTimeMillis: Long = 0L,
    val disconnectCauseLabel: String? = null,
    val isConference: Boolean = false,
    val conferenceParticipants: List<ConferenceParticipant> = emptyList(),
    val isHdVoice: Boolean = false,
    val isWifiCall: Boolean = false,
    val videoState: Int = VideoProfile.STATE_AUDIO_ONLY,
    val isVideoCrbt: Boolean = false,
    val isVideoCrbtAllowed: Boolean = true,
    val canUpgradeToVideo: Boolean = false,
    val isUsingFrontCamera: Boolean = true,
    val peerVideoWidth: Int = 0,
    val peerVideoHeight: Int = 0,
    val canHold: Boolean = false,
    val canMute: Boolean = true,
    val canMerge: Boolean = false,
    val canSwap: Boolean = false,
    val canAddCall: Boolean = false,
    val simLabel: String? = null,
    val simSlotIndex: Int? = null,
    val simAccentColor: Int? = null,
    val geocodedLocation: String? = null,
    val callerIdLabel: String? = null,
    val callerIdIsRisk: Boolean = false,
    val callerIdIsVerified: Boolean = false,
) {
    val isVideoCall: Boolean
        get() = VideoProfile.isVideo(videoState)

    val isShowingVideoCrbt: Boolean
        get() = isVideoCrbt && isVideoCrbtAllowed

    val isActiveFullVideoCall: Boolean
        get() = isVideoCall && !isVideoCrbt && status != CallStatus.RINGING

    val isLocalVideoActive: Boolean
        get() = VideoProfile.isTransmissionEnabled(videoState) && !VideoProfile.isPaused(videoState)

    val isRemoteVideoActive: Boolean
        get() = VideoProfile.isReceptionEnabled(videoState)
}

data class PostDialPrompt(
    val callId: String,
    val remainingDigits: String,
)

data class CallDisconnectError(
    val title: String,
    val message: String,
    val showNetworkSettings: Boolean = false,
    val canRetryAnyway: Boolean = false,
)

data class InCallUiState(
    val primaryCall: CallInfo? = null,
    val secondaryCall: CallInfo? = null,
    val allCalls: List<CallInfo> = emptyList(),
    val isMuted: Boolean = false,
    val currentEndpoint: AudioEndpointUi = AudioEndpointUi(
        id = "earpiece",
        name = "",
        type = AudioEndpointType.EARPIECE,
    ),
    val availableEndpoints: List<AudioEndpointUi> = emptyList(),
    val dtmfTyped: String = "",
    val postDialPrompt: PostDialPrompt? = null,
    val pendingPhoneAccountSelection: PendingPhoneAccountSelection? = null,
    val pendingVideoUpgradeRequest: PendingVideoUpgradeRequest? = null,
    val pendingDisconnectError: CallDisconnectError? = null,
    val isRecording: Boolean = false,
    val recordingStartMillis: Long = 0L,
    val statusBannerMessage: String? = null,
    val showFirstTimeCrbtTip: Boolean = false,
    val canAddCall: Boolean = true,
) {
    val hasActiveCall: Boolean
        get() = primaryCall != null && primaryCall.status != CallStatus.DISCONNECTED

    val isSpeakerOn: Boolean
        get() = currentEndpoint.type == AudioEndpointType.SPEAKER
}
