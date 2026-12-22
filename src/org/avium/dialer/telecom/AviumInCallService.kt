package org.avium.dialer.telecom

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import org.avium.dialer.InCallActivity

class AviumInCallService : InCallService() {

    private var isForegroundStarted = false

    override fun onBind(intent: Intent?): IBinder? {
        val binder = super.onBind(intent)
        CallNotificationManager.ensureChannels(this)
        CallManager.attachService(this)
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopCallForeground()
        CallManager.detachService(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopCallForeground()
        CallManager.detachService(this)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.addCall(call)
        if (call.parent == null) {
            launchInCallUi()
        }
    }

    override fun onCanAddCallChanged(canAddCall: Boolean) {
        super.onCanAddCallChanged(canAddCall)
        CallManager.onCanAddCallChanged(canAddCall)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        CallManager.removeCall(call)
    }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        CallManager.onCallEndpointChanged(callEndpoint)
    }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        CallManager.onAvailableEndpointsChanged(availableEndpoints)
    }

    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        CallManager.onMuteStateChanged(isMuted)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        CallManager.onLegacyAudioStateChanged(audioState)
    }

    fun syncForegroundAndNotification(state: InCallUiState) {
        if (!state.hasActiveCall) {
            stopCallForeground()
            return
        }
        val notification = CallNotificationManager.buildCallNotification(this, state) ?: return
        val hasMicPerm = checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val fgsType = if (hasMicPerm) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        }
        runCatching {
            startForeground(
                CallNotificationManager.CALL_NOTIFICATION_ID,
                notification,
                fgsType,
            )
            isForegroundStarted = true
        }.onFailure {
            // Fallback to phoneCall-only foreground service type if microphone FGS is restricted.
            runCatching {
                startForeground(
                    CallNotificationManager.CALL_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
                )
                isForegroundStarted = true
            }
        }
    }

    private fun stopCallForeground() {
        if (isForegroundStarted) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isForegroundStarted = false
        }
        CallNotificationManager.cancelCallNotification(this)
    }

    private fun launchInCallUi() {
        val intent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        runCatching { startActivity(intent) }
    }
}
