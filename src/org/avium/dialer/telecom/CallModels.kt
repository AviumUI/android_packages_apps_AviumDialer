package org.avium.dialer.telecom

import android.telecom.CallEndpoint

enum class CallStatus {
    NEW,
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
)

data class CallInfo(
    val id: String,
    val number: String,
    val displayName: String,
    val photoUri: String? = null,
    val status: CallStatus = CallStatus.NEW,
    val connectTimeMillis: Long = 0L,
    val isConference: Boolean = false,
    val isHdVoice: Boolean = false,
    val isWifiCall: Boolean = false,
    val canHold: Boolean = false,
    val canMute: Boolean = true,
    val canMerge: Boolean = false,
    val canSwap: Boolean = false,
    val canAddCall: Boolean = false,
    val simLabel: String? = null,
)

data class PostDialPrompt(
    val callId: String,
    val remainingDigits: String,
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
    val canAddCall: Boolean = true,
) {
    val hasActiveCall: Boolean
        get() = primaryCall != null && primaryCall.status != CallStatus.DISCONNECTED

    val isSpeakerOn: Boolean
        get() = currentEndpoint.type == AudioEndpointType.SPEAKER
}
