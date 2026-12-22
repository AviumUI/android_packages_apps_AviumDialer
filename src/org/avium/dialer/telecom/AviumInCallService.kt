package org.avium.dialer.telecom

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.NotificationManager
import android.os.PowerManager
import android.content.Intent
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
        CallNotificationManager.ensureChannels(this)
        // Attach before super.onBind so early Telecom callbacks (calls & audio endpoints) are captured.
        CallManager.attachService(this)
        return super.onBind(intent)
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

    override fun onBringToForeground(showDialpad: Boolean) {
        super.onBringToForeground(showDialpad)
        launchInCallUi(showDialpad = showDialpad)
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.addCall(call)
        if (call.parent == null) {
            val isIncomingRinging = call.details.state == Call.STATE_RINGING ||
                (call.details.callDirection == Call.Details.DIRECTION_INCOMING &&
                    call.details.state != Call.STATE_ACTIVE &&
                    call.details.state != Call.STATE_HOLDING)
            // Launch full-screen InCallActivity for outgoing calls, locked/screen-off incoming calls,
            // or whenever notifications / the incoming call channel are disabled so calls are never missed.
            if (!isIncomingRinging || isDeviceLockedOrScreenOff() || !canShowIncomingCallNotification()) {
                launchInCallUi(showDialpad = false)
            }
        }
    }

    private fun isDeviceLockedOrScreenOff(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isInteractive) return true
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) return true
        return false
    }

    private fun canShowIncomingCallNotification(): Boolean {
        CallNotificationManager.ensureChannels(this)
        val nm = getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.areNotificationsEnabled()) return false
        val channel = nm.getNotificationChannel(CallNotificationManager.CHANNEL_INCOMING)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return false
        }
        return true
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
        // Use FOREGROUND_SERVICE_TYPE_PHONE_CALL only: FOREGROUND_SERVICE_TYPE_MICROPHONE
        // triggers while-in-use SecurityException on Android 14+ when started from background
        // (such as an incoming call), and voice call audio is routed by Telephony/Audio HAL.
        val started = runCatching {
            startForeground(
                CallNotificationManager.CALL_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL,
            )
            isForegroundStarted = true
            true
        }.getOrDefault(false)

        if (!started) {
            // Ensure incoming/ongoing call notification and full-screen intent are still posted.
            runCatching {
                getSystemService(NotificationManager::class.java)
                    ?.notify(CallNotificationManager.CALL_NOTIFICATION_ID, notification)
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

    fun launchInCallUi(showDialpad: Boolean = false) {
        val intent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            if (showDialpad) {
                putExtra(InCallActivity.EXTRA_SHOW_DIALPAD, true)
            }
        }
        val options = runCatching {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        }.getOrNull()
        runCatching {
            if (options != null) {
                startActivity(intent, options)
            } else {
                startActivity(intent)
            }
        }
    }
}
