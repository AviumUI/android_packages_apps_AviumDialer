package org.avium.dialer.telecom

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import java.util.Locale
import java.util.concurrent.Executors

class MissedCallNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        val rawNumber = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER).orEmpty().trim()

        if (count <= 0) {
            CallNotificationManager.cancelAllMissedCallNotifications(context)
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        executor.execute {
            try {
                val resolvedName = if (count == 1 && rawNumber.isNotBlank()) {
                    resolveContactName(appContext, rawNumber)
                        ?: formatNumber(rawNumber)
                } else {
                    ""
                }
                CallNotificationManager.postMissedCallsFromTelecom(
                    context = appContext,
                    count = count,
                    displayName = resolvedName,
                    number = rawNumber,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun resolveContactName(context: Context, number: String): String? {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number),
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    private fun formatNumber(number: String): String = runCatching {
        PhoneNumberUtils.formatNumber(number, Locale.getDefault().country) ?: number
    }.getOrDefault(number)

    companion object {
        private val executor = Executors.newSingleThreadExecutor()
    }
}
