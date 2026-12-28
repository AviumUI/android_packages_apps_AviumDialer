package org.avium.dialer.telecom

import android.app.ActivityOptions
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
import android.telephony.PhoneNumberUtils
import android.util.LruCache
import org.avium.dialer.DialerActivity
import org.avium.dialer.InCallActivity
import org.avium.dialer.R
import org.avium.dialer.data.DialerPreferences
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object CallNotificationManager {

    const val CALL_NOTIFICATION_ID = 1001
    private const val MISSED_CALL_NOTIFICATION_ID = 2001
    private const val BLOCKED_CALL_NOTIFICATION_BASE_ID = 3000
    private const val BLOCKED_NOTIFY_DEDUPE_WINDOW_MS = 10_000L

    const val CHANNEL_INCOMING = "avium_dialer_incoming"
    const val CHANNEL_ONGOING = "avium_dialer_ongoing"
    const val CHANNEL_MISSED = "avium_dialer_missed"
    const val CHANNEL_BLOCKED = "avium_dialer_blocked"

    private val circularIconCache = LruCache<String, Bitmap>(16)
    @Volatile
    private var lastAlertedRingingCallId: String? = null
    private val recentBlockedNotifications = ConcurrentHashMap<String, Long>()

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

        val blocked = NotificationChannel(
            CHANNEL_BLOCKED,
            context.getString(R.string.notif_channel_blocked),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_blocked_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        nm.createNotificationChannels(listOf(incoming, ongoing, missed, blocked))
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
        val balOptions = runCatching {
            ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        }.getOrNull()

        val contentPi = PendingIntent.getActivity(
            context,
            100,
            inCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            balOptions,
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
            CallStatus.SELECT_PHONE_ACCOUNT -> context.getString(R.string.incall_state_select_account)
            CallStatus.DIALING, CallStatus.CONNECTING, CallStatus.NEW ->
                context.getString(R.string.notif_short_dialing)
            CallStatus.HOLDING -> context.getString(R.string.notif_short_holding)
            CallStatus.ACTIVE -> null
            else -> null
        }

        val baseContentText = when (call.status) {
            CallStatus.RINGING -> context.getString(R.string.notif_text_incoming)
            CallStatus.SELECT_PHONE_ACCOUNT -> context.getString(R.string.incall_state_select_account)
            CallStatus.DIALING, CallStatus.CONNECTING, CallStatus.NEW ->
                context.getString(R.string.notif_text_dialing)
            CallStatus.HOLDING -> context.getString(R.string.notif_text_holding)
            CallStatus.ACTIVE -> context.getString(R.string.notif_text_active)
            else -> context.getString(R.string.notif_text_active)
        }
        val contentText = buildList {
            if (!call.callerIdLabel.isNullOrBlank()) {
                val badge = if (call.callerIdIsRisk) "⚠️ ${call.callerIdLabel}" else call.callerIdLabel
                add(badge)
            }
            if (!call.geocodedLocation.isNullOrBlank() && call.status == CallStatus.RINGING) {
                add(call.geocodedLocation)
            }
            add(baseContentText)
        }.joinToString(" · ")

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
            .setOnlyAlertOnce(
                if (isRinging) {
                    val alreadyAlerted = lastAlertedRingingCallId == call.id
                    if (!alreadyAlerted) lastAlertedRingingCallId = call.id
                    alreadyAlerted
                } else {
                    lastAlertedRingingCallId = null
                    true
                },
            )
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

            val speakerLabelRes = if (state.isSpeakerOn) {
                when {
                    state.availableEndpoints.any { it.type == AudioEndpointType.BLUETOOTH } ->
                        R.string.audio_route_bluetooth
                    state.availableEndpoints.any { it.type == AudioEndpointType.WIRED_HEADSET } ->
                        R.string.audio_route_wired
                    else -> R.string.notif_action_earpiece
                }
            } else {
                R.string.notif_action_speaker
            }
            val speakerLabel = context.getString(speakerLabelRes)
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
        lastAlertedRingingCallId = null
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(CALL_NOTIFICATION_ID)
    }

    fun postMissedCallsFromTelecom(
        context: Context,
        count: Int,
        displayName: String,
        number: String,
    ) {
        if (count <= 0) {
            cancelAllMissedCallNotifications(context)
            return
        }
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val title = if (count == 1) {
            context.getString(R.string.notif_missed_title)
        } else {
            context.getString(R.string.notif_missed_multiple_title, count)
        }
        val text = if (count == 1) {
            displayName.trim()
                .ifEmpty { number.trim() }
                .ifEmpty { context.getString(R.string.unknown_caller) }
        } else {
            context.getString(R.string.notif_missed_multiple_text)
        }

        val openRecentsIntent = Intent(context, DialerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DialerActivity.EXTRA_INITIAL_TAB, DialerActivity.TAB_RECENTS)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            MISSED_CALL_NOTIFICATION_ID,
            openRecentsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_DISMISS_MISSED
            putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, MISSED_CALL_NOTIFICATION_ID)
        }
        val dismissPi = PendingIntent.getBroadcast(
            context,
            MISSED_CALL_NOTIFICATION_ID + 200,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_notif_call_missed)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(Notification.CATEGORY_MISSED_CALL)
            .setContentIntent(contentPi)
            .setDeleteIntent(dismissPi)

        if (count == 1 && number.isNotBlank()) {
            val callBackIntent = Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_CALL_BACK
                putExtra(CallActionReceiver.EXTRA_NUMBER, number)
                putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, MISSED_CALL_NOTIFICATION_ID)
            }
            val callBackPi = PendingIntent.getBroadcast(
                context,
                MISSED_CALL_NOTIFICATION_ID + 100,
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

            val smsIntent = Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_MESSAGE_MISSED
                putExtra(CallActionReceiver.EXTRA_NUMBER, number)
                putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, MISSED_CALL_NOTIFICATION_ID)
            }
            val smsPi = PendingIntent.getBroadcast(
                context,
                MISSED_CALL_NOTIFICATION_ID + 300,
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

        builder.addAction(
            Notification.Action.Builder(
                null as Icon?,
                context.getString(R.string.notif_action_dismiss),
                dismissPi,
            ).build(),
        )

        runCatching { nm.notify(MISSED_CALL_NOTIFICATION_ID, builder.build()) }
    }

    fun cancelMissedCallNotification(context: Context, notifId: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(notifId)
    }

    fun cancelAllMissedCallNotifications(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(MISSED_CALL_NOTIFICATION_ID)
    }

    fun showBlockedCallNotification(
        context: Context,
        number: String,
        displayName: String? = null,
        matchedPrefix: String? = null,
        blockReason: String? = null,
    ) {
        if (!DialerPreferences.isBlockedCallNotifyEnabled(context)) return
        val cleaned = number.trim()
        val digits = cleaned.filter { it.isDigit() }
        val dedupeKey = when {
            digits.length > 11 -> digits.takeLast(11)
            digits.isNotEmpty() -> digits
            cleaned.isNotEmpty() -> cleaned
            else -> "unknown"
        }
        val now = System.currentTimeMillis()
        val prev = recentBlockedNotifications[dedupeKey]
        if (prev != null && now - prev < BLOCKED_NOTIFY_DEDUPE_WINDOW_MS) {
            return
        }
        recentBlockedNotifications.entries.removeIf { (_, ts) ->
            now - ts >= BLOCKED_NOTIFY_DEDUPE_WINDOW_MS
        }
        recentBlockedNotifications[dedupeKey] = now

        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val formatted = if (cleaned.isNotEmpty()) {
            runCatching { PhoneNumberUtils.formatNumber(cleaned, Locale.getDefault().country) ?: cleaned }
                .getOrDefault(cleaned)
        } else {
            context.getString(R.string.unknown_caller)
        }
        val callerLabel = if (!displayName.isNullOrBlank() &&
            displayName != cleaned &&
            displayName != formatted
        ) {
            "$displayName ($formatted)"
        } else {
            formatted
        }

        val notifId = BLOCKED_CALL_NOTIFICATION_BASE_ID + ((dedupeKey.hashCode() and 0x7FFFFFFF) % 500)

        val manageIntent = Intent(context, DialerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DialerActivity.EXTRA_OPEN_BLOCKED_MANAGER, true)
        }
        val managePi = PendingIntent.getActivity(
            context,
            notifId,
            manageIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = when {
            !matchedPrefix.isNullOrBlank() ->
                context.getString(R.string.notif_blocked_prefix_text, callerLabel, matchedPrefix)
            !blockReason.isNullOrBlank() ->
                context.getString(R.string.notif_blocked_reason_text, callerLabel, blockReason)
            else ->
                context.getString(R.string.notif_blocked_call_text, callerLabel)
        }

        val builder = Notification.Builder(context, CHANNEL_BLOCKED)
            .setSmallIcon(R.drawable.ic_notif_call_missed)
            .setContentTitle(context.getString(R.string.notif_blocked_call_title))
            .setContentText(contentText)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(now)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(managePi)

        if (cleaned.isNotEmpty() && matchedPrefix.isNullOrBlank() && blockReason.isNullOrBlank()) {
            val unblockIntent = Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_UNBLOCK_NUMBER
                putExtra(CallActionReceiver.EXTRA_NUMBER, cleaned)
                putExtra(CallActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
            }
            val unblockPi = PendingIntent.getBroadcast(
                context,
                notifId + 1000,
                unblockIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                Notification.Action.Builder(
                    null as Icon?,
                    context.getString(R.string.notif_action_unblock),
                    unblockPi,
                ).build(),
            )
        }

        builder.addAction(
            Notification.Action.Builder(
                null as Icon?,
                context.getString(R.string.notif_action_manage_blocked),
                managePi,
            ).build(),
        )

        runCatching { nm.notify(notifId, builder.build()) }
    }

    fun cancelBlockedCallNotification(context: Context, notifId: Int) {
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
