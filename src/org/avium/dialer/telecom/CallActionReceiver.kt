package org.avium.dialer.telecom

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.TelecomManager

class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val callId = intent.getStringExtra(EXTRA_CALL_ID)

        when (action) {
            ACTION_ANSWER -> CallManager.answer(callId)
            ACTION_DECLINE -> CallManager.reject(callId)
            ACTION_HANG_UP -> CallManager.disconnect(callId)
            ACTION_TOGGLE_MUTE -> CallManager.toggleMute()
            ACTION_TOGGLE_SPEAKER -> CallManager.toggleSpeaker()
            ACTION_CALL_BACK -> {
                val number = intent.getStringExtra(EXTRA_NUMBER)
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notifId > 0) {
                    CallNotificationManager.cancelMissedCallNotification(context, notifId)
                }
                if (!number.isNullOrBlank()) {
                    placeCallBack(context, number)
                }
            }
            ACTION_DISMISS_MISSED -> {
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notifId > 0) {
                    CallNotificationManager.cancelMissedCallNotification(context, notifId)
                }
            }
        }
    }

    private fun placeCallBack(context: Context, number: String) {
        val uri = Uri.fromParts("tel", number, null)
        val hasCallPerm = context.checkSelfPermission(Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCallPerm) {
            val telecom = context.getSystemService(TelecomManager::class.java)
            if (telecom != null) {
                runCatching {
                    telecom.placeCall(uri, null)
                    return
                }
            }
        }
        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(dialIntent) }
    }

    companion object {
        const val ACTION_ANSWER = "org.avium.dialer.action.ANSWER"
        const val ACTION_DECLINE = "org.avium.dialer.action.DECLINE"
        const val ACTION_HANG_UP = "org.avium.dialer.action.HANG_UP"
        const val ACTION_TOGGLE_MUTE = "org.avium.dialer.action.TOGGLE_MUTE"
        const val ACTION_TOGGLE_SPEAKER = "org.avium.dialer.action.TOGGLE_SPEAKER"
        const val ACTION_CALL_BACK = "org.avium.dialer.action.CALL_BACK"
        const val ACTION_DISMISS_MISSED = "org.avium.dialer.action.DISMISS_MISSED"

        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_NUMBER = "extra_number"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
