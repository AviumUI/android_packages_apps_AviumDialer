package org.avium.dialer.telecom

import android.os.UserManager
import android.provider.BlockedNumberContract
import android.telecom.Call
import android.telecom.CallScreeningService
import java.util.concurrent.Executors

/**
 * Pixel-aligned CallScreeningService backed by Android's BlockedNumberContract.
 * Screens incoming calls on a background thread and rejects/silences blocked numbers
 * cleanly before ringing, while allowing all other calls immediately.
 */
class AviumCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val number = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()
        if (number.isEmpty()) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val appContext = applicationContext
        executor.execute {
            val isBlocked = runCatching {
                val um = appContext.getSystemService(UserManager::class.java)
                if (um != null && !um.isUserUnlocked) {
                    false
                } else {
                    BlockedNumberContract.canCurrentUserBlockNumbers(appContext) &&
                        BlockedNumberContract.isBlocked(appContext, number)
                }
            }.getOrDefault(false)

            val response = if (isBlocked) {
                CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(true)
                    .build()
            } else {
                CallResponse.Builder().build()
            }
            runCatching { respondToCall(callDetails, response) }
            if (isBlocked) {
                CallNotificationManager.showBlockedCallNotification(appContext, number)
            }
        }
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()
    }
}
