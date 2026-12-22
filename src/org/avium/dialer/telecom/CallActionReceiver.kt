package org.avium.dialer.telecom

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.telecom.TelecomManager
import android.widget.Toast
import org.avium.dialer.R
import java.util.concurrent.Executors

class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val callId = intent.getStringExtra(EXTRA_CALL_ID)

        when (action) {
            ACTION_ANSWER -> {
                val state = CallManager.uiState.value
                val targetCall = callId?.let { id -> state.allCalls.firstOrNull { it.id == id } }
                    ?: state.primaryCall
                val isGenuineVideoIncoming = targetCall != null &&
                    targetCall.isVideoCall &&
                    !targetCall.isVideoCrbt
                if (isGenuineVideoIncoming) {
                    CallManager.answerAsVideo(callId)
                    runCatching {
                        val inCall = Intent(context, org.avium.dialer.InCallActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        }
                        context.startActivity(inCall)
                    }
                } else {
                    CallManager.answer(callId)
                }
            }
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
                clearMissedCallsFlag(context)
                if (!number.isNullOrBlank()) {
                    placeCallBack(context, number)
                }
            }
            ACTION_MESSAGE_MISSED -> {
                val number = intent.getStringExtra(EXTRA_NUMBER)
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notifId > 0) {
                    CallNotificationManager.cancelMissedCallNotification(context, notifId)
                }
                clearMissedCallsFlag(context)
                if (!number.isNullOrBlank()) {
                    val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    runCatching { context.startActivity(smsIntent) }
                }
            }
            ACTION_DISMISS_MISSED -> {
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notifId > 0) {
                    CallNotificationManager.cancelMissedCallNotification(context, notifId)
                }
                clearMissedCallsFlag(context)
            }
            ACTION_UNBLOCK_NUMBER -> {
                val number = intent.getStringExtra(EXTRA_NUMBER)?.trim().orEmpty()
                val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notifId > 0) {
                    CallNotificationManager.cancelBlockedCallNotification(context, notifId)
                }
                if (number.isNotEmpty()) {
                    val appContext = context.applicationContext
                    val pendingResult = goAsync()
                    unblockExecutor.execute {
                        try {
                            val unblocked = runCatching {
                                BlockedNumberContract.canCurrentUserBlockNumbers(appContext) &&
                                    BlockedNumberContract.unblock(appContext, number) > 0
                            }.getOrDefault(false)
                            if (unblocked) {
                                Handler(Looper.getMainLooper()).post {
                                    Toast.makeText(
                                        appContext,
                                        R.string.detail_number_unblocked,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }
        }
    }

    private fun clearMissedCallsFlag(context: Context) {
        runCatching {
            context.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification()
        }
        if (context.checkSelfPermission(Manifest.permission.WRITE_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                val values = ContentValues().apply {
                    put(CallLog.Calls.NEW, 0)
                    put(CallLog.Calls.IS_READ, 1)
                }
                context.contentResolver.update(
                    CallLog.Calls.CONTENT_URI,
                    values,
                    "${CallLog.Calls.TYPE} = ? AND (${CallLog.Calls.NEW} = 1 OR ${CallLog.Calls.IS_READ} = 0 OR ${CallLog.Calls.IS_READ} IS NULL)",
                    arrayOf(CallLog.Calls.MISSED_TYPE.toString()),
                )
            }
        }
    }

    private fun placeCallBack(context: Context, number: String) {
        val uri = Uri.fromParts("tel", number.trim(), null)
        val hasCallPerm = context.checkSelfPermission(Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCallPerm) {
            val telecom = context.getSystemService(TelecomManager::class.java)
            if (telecom != null) {
                val placed = runCatching {
                    telecom.placeCall(uri, Bundle())
                    true
                }.getOrDefault(false)
                if (placed) return
            }
            val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (runCatching { context.startActivity(callIntent); true }.getOrDefault(false)) {
                return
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
        const val ACTION_MESSAGE_MISSED = "org.avium.dialer.action.MESSAGE_MISSED"
        const val ACTION_DISMISS_MISSED = "org.avium.dialer.action.DISMISS_MISSED"
        const val ACTION_UNBLOCK_NUMBER = "org.avium.dialer.action.UNBLOCK_NUMBER"

        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_NUMBER = "extra_number"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        private val unblockExecutor = Executors.newSingleThreadExecutor()
    }
}
