package org.avium.dialer

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.CallLog
import org.avium.dialer.data.DialerPreferences
import org.avium.dialer.telecom.CallNotificationManager
import java.util.concurrent.Executors

class AviumDialerApp : Application() {

    private val blockedObserverExecutor = Executors.newSingleThreadExecutor()
    private val blockedCallLogObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            blockedObserverExecutor.execute { checkNewBlockedCalls() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        CallNotificationManager.ensureChannels(this)
        registerBlockedCallObserver()
    }

    private fun registerBlockedCallObserver() {
        blockedObserverExecutor.execute { seedLastNotifiedBlockedIdIfNeeded() }
        runCatching {
            contentResolver.registerContentObserver(
                CallLog.Calls.CONTENT_URI,
                true,
                blockedCallLogObserver,
            )
        }
    }

    private fun canQueryBlockedLogs(): Boolean {
        val um = getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) return false
        return checkSelfPermission(Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun seedLastNotifiedBlockedIdIfNeeded() {
        if (!canQueryBlockedLogs()) return
        if (DialerPreferences.getLastNotifiedBlockedCallId(this) >= 0L) return
        runCatching {
            var maxId = 0L
            contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID),
                "${CallLog.Calls.TYPE} = ?",
                arrayOf(CallLog.Calls.BLOCKED_TYPE.toString()),
                "${CallLog.Calls._ID} DESC",
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    maxId = cursor.getLong(0)
                }
            }
            DialerPreferences.setLastNotifiedBlockedCallId(this, maxId)
        }
    }

    private fun checkNewBlockedCalls() {
        if (!canQueryBlockedLogs()) return
        val lastNotified = DialerPreferences.getLastNotifiedBlockedCallId(this)
        runCatching {
            if (lastNotified < 0L) {
                // First observation after permission grant: seed max ID and only notify calls blocked within last 30s.
                val recentCutoff = System.currentTimeMillis() - 30_000L
                var maxId = 0L
                contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(
                        CallLog.Calls._ID,
                        CallLog.Calls.NUMBER,
                        CallLog.Calls.CACHED_NAME,
                        CallLog.Calls.DATE,
                    ),
                    "${CallLog.Calls.TYPE} = ?",
                    arrayOf(CallLog.Calls.BLOCKED_TYPE.toString()),
                    "${CallLog.Calls._ID} DESC",
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        maxId = cursor.getLong(0)
                        val number = cursor.getString(1).orEmpty().trim()
                        val cachedName = cursor.getString(2)?.takeIf { it.isNotBlank() }
                        val dateMillis = cursor.getLong(3)
                        if (dateMillis >= recentCutoff) {
                            CallNotificationManager.showBlockedCallNotification(this, number, cachedName)
                        }
                    }
                }
                DialerPreferences.setLastNotifiedBlockedCallId(this, maxId)
                return
            }

            var maxId = lastNotified
            contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                ),
                "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls._ID} > ?",
                arrayOf(CallLog.Calls.BLOCKED_TYPE.toString(), lastNotified.toString()),
                "${CallLog.Calls._ID} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val number = cursor.getString(1).orEmpty().trim()
                    val cachedName = cursor.getString(2)?.takeIf { it.isNotBlank() }
                    if (id > maxId) maxId = id
                    CallNotificationManager.showBlockedCallNotification(this, number, cachedName)
                }
            }
            if (maxId > lastNotified) {
                DialerPreferences.setLastNotifiedBlockedCallId(this, maxId)
            }
        }
    }
}
