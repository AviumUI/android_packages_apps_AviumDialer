package org.avium.dialer.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.util.LruCache
import org.avium.dialer.DialerActivity
import org.avium.dialer.InCallActivity
import org.avium.dialer.R

object CallNotificationManager {

    const val CALL_NOTIFICATION_ID = 1001
    private const val MISSED_CALL_NOTIFICATION_BASE_ID = 2000

    const val CHANNEL_INCOMING = "avium_dialer_incoming"
    const val CHANNEL_ONGOING = "avium_dialer_ongoing"
    const val CHANNEL_MISSED = "avium_dialer_missed"

    private val circularIconCache = LruCache<String, Bitmap>(16)

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val incoming = NotificationChannel(
            CHANNEL_INCOMING,
            context.getString(R.string.notif_channel_incoming),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_incoming_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }

        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            context.getString(R.string.notif_channel_ongoing),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_ongoing_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val missed = NotificationChannel(
            CHANNEL_MISSED,
            context.getString(R.string.notif_channel_missed),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_missed_desc)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        nm.createNotificationChannels(listOf(incoming, ongoing, missed))
    }

    fun buildCallNotification(
        context: Context,
        state: InCallUiState,
    ): Notification? {
        val call = state.primaryCall ?: return null
        ensureChannels(context)

        val isRinging = call.status == CallStatus.RINGING
        val channelId = if (isRinging) CHANNEL_INCOMING else CHANNEL_ONGOING

        val nonBlankCallerName = call.displayName.trim()
            .ifEmpty { call.number.trim() }
            .ifEmpty { context.getString(R.string.unknown_caller) }

        val personBuilder = Person.Builder()
            .setName(nonBlankCallerName)
            .setImportant(true)

        loadCachedCircularIcon(call.photoUri)?.let { icon ->
            personBuilder.setIcon(icon)
        }
        val caller = personBuilder.build()

        val inCallIntent = Intent(context, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val contentPi = PendingIntent.getActivity(
            context,
            100,
            inCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callStyle = if (isRinging) {
            val answerPi = actionPendingIntent(
                context,
                101,
                CallActionReceiver.ACTION_ANSWER,
                call.id,
            )
            val declinePi = actionPendingIntent(
                context,
                102,
                CallActionReceiver.ACTION_DECLINE,
                call.id,
            )
            Notification.CallStyle.forIncomingCall(caller, declinePi, answerPi)
        } else {
            val hangUpPi = actionPendingIntent(
                context,
                103,
                CallActionReceiver.ACTION_HANG_UP,
                call.id,
            )
            Notification.CallStyle.forOngoingCall(caller, hangUpPi)
        }

        val shortCriticalText: String? = when (call.status) {
            CallStatus.RINGING -> context.getString(R.string.notif_short_incoming)
            CallStatus.DIALING, CallStatus.CONNECTING, CallStatus.NEW ->
                context.getString(R.string.notif_short_dialing)
            CallStatus.HOLDING -> context.getString(R.string.notif_short_holding)
            CallStatus.ACTIVE -> null
            else -> null
        }

        val contentText = when (call.status) {
            CallStatus.RINGING -> context.getString(R.string.notif_text_incoming)
            CallStatus.DIALING, CallStatus.CONNECTING, CallStatus.NEW ->
                context.getString(R.string.notif_text_dialing)
            CallStatus.HOLDING -> context.getString(R.string.notif_text_holding)
            CallStatus.ACTIVE -> context.getString(R.string.notif_text_active)
            else -> context.getString(R.string.notif_text_active)
        }

        val extras = Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
            if (shortCriticalText != null) {
                putString("android.shortCriticalText", shortCriticalText)
            }
        }

        val builder = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notif_call)
            .setContentTitle(nonBlankCallerName)
            .setContentText(contentText)
            .setStyle(callStyle)
            .setContentIntent(contentPi)
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setColorized(false)
            .setOnlyAlertOnce(!isRinging)
            .setRequestPromotedOngoing(true)
            .addExtras(extras)

        if (shortCriticalText != null) {
            runCatching { builder.setShortCriticalText(shortCriticalText) }
        }

        if (call.status == CallStatus.ACTIVE && call.connectTimeMillis > 0L) {
            builder.setShowWhen(true)
            builder.setUsesChronometer(true)
            builder.setWhen(call.connectTimeMillis)
        } else {
            builder.setShowWhen(false)
            builder.setUsesChronometer(false)
        }

        if (isRinging) {
            builder.setFullScreenIntent(contentPi, true)
        } else {
            val muteLabel = context.getString(
                if (state.isMuted) R.string.notif_action_unmute else R.string.notif_action_mute,
            )
            val mutePi = actionPendingIntent(
                context,
                104,
                CallActionReceiver.ACTION_TOGGLE_MUTE,
                call.id,
            )
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_notif_mic_off),
                    muteLabel,
                    mutePi,
                ).build(),
            )

            val speakerLabel = context.getString(
                if (state.isSpeakerOn) R.string.notif_action_earpiece else R.string.notif_action_speaker,
            )
            val speakerPi = actionPendingIntent(
                context,
                105,
                CallActionReceiver.ACTION_TOGGLE_SPEAKER,
                call.id,
            )
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_notif_volume_up),
                    speakerLabel,
                    speakerPi,
                ).build(),
            )
        }

        return builder.build()
    }

    fun cancelCallNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(CALL_NOTIFICATION_ID)
    }

    fun postMissedCallNotification(
        context: Context,
        displayName: String,
        number: String,
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val callerText = displayName.trim()
            .ifEmpty { number.trim() }
            .ifEmpty { context.getString(R.string.unknown_caller) }

        val notifId = MISSED_CALL_NOTIFICATION_BASE_ID + ((number.hashCode() and 0x7FFF) % 500)

        val openRecentsIntent = Intent(context, DialerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DialerActivity.EXTRA_INITIAL_TAB, DialerActivity.TAB_RECENTS)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openRecentsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_notif_call_missed)
            .setContentTitle(context.getString(R.string.notif_missed_title))
            .setContentText(callerText)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(Notification.CATEGORY_MISSED_CALL)
            .setContentIntent(contentPi)

        if (number.isNotBlank()) {
            val callBackIntent = Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_CALL_BACK
                putExtra(CallActionReceiver.EXTRA_NUMBER, number)
                putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
            }
            val callBackPi = PendingIntent.getBroadcast(
                context,
                notifId + 1000,
                callBackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_notif_call),
                    context.getString(R.string.notif_action_call_back),
                    callBackPi,
                ).build(),
            )

            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val smsPi = PendingIntent.getActivity(
                context,
                notifId + 3000,
                smsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                Notification.Action.Builder(
                    null as Icon?,
                    context.getString(R.string.notif_action_message),
                    smsPi,
                ).build(),
            )
        }

        val dismissIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_DISMISS_MISSED
            putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            notifId + 2000,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        builder.addAction(
            Notification.Action.Builder(
                null as Icon?,
                context.getString(R.string.notif_action_dismiss),
                dismissPi,
            ).build(),
        )

        runCatching { nm.notify(notifId, builder.build()) }
    }

    fun cancelMissedCallNotification(context: Context, notifId: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(notifId)
    }

    private fun actionPendingIntent(
        context: Context,
        requestCode: Int,
        action: String,
        callId: String,
    ): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java).apply {
            this.action = action
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun decodeAndCacheCircularBitmap(context: Context, photoUri: String?) {
        if (photoUri.isNullOrBlank()) return
        if (circularIconCache.get(photoUri) != null) return
        runCatching {
            val uri = Uri.parse(photoUri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 192) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = BitmapFactory.decodeStream(stream, null, decodeOpts) ?: return@use
                val side = minOf(raw.width, raw.height)
                if (side <= 0) {
                    raw.recycle()
                    return@use
                }
                val size = side.coerceAtMost(192)
                val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val radius = size / 2f
                canvas.drawCircle(radius, radius, radius, paint)
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                val srcLeft = (raw.width - side) / 2
                val srcTop = (raw.height - side) / 2
                val srcRect = Rect(srcLeft, srcTop, srcLeft + side, srcTop + side)
                val dstRect = Rect(0, 0, size, size)
                canvas.drawBitmap(raw, srcRect, dstRect, paint)
                raw.recycle()
                circularIconCache.put(photoUri, out)
            }
        }
    }

    private fun loadCachedCircularIcon(photoUri: String?): Icon? {
        if (photoUri.isNullOrBlank()) return null
        val bmp = circularIconCache.get(photoUri) ?: return null
        return if (!bmp.isRecycled) Icon.createWithBitmap(bmp) else null
    }
}
