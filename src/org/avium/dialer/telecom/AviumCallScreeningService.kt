package org.avium.dialer.telecom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.UserManager
import android.provider.BlockedNumberContract
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import org.avium.dialer.R
import org.avium.dialer.data.CallerIdKind
import org.avium.dialer.data.DialerPreferences
import org.avium.dialer.data.PhoneIntelligence
import java.util.concurrent.Executors

/**
 * Pixel-aligned CallScreeningService backed by Android's BlockedNumberContract,
 * prefix rules, contacts whitelist, user custom tags, and smart anti-spam rules.
 */
class AviumCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val number = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()
        val presentation = callDetails.handlePresentation
        val isHiddenOrUnknown = number.isEmpty() || presentation != TelecomManager.PRESENTATION_ALLOWED
        val appContext = applicationContext

        executor.execute {
            val um = appContext.getSystemService(UserManager::class.java)
            val userUnlocked = um == null || um.isUserUnlocked

            // 1. Hidden / private / unknown caller blocking
            if (isHiddenOrUnknown) {
                val blockHidden = DialerPreferences.isBlockHiddenUnknownEnabled(appContext)
                if (blockHidden) {
                    val response = CallResponse.Builder()
                        .setDisallowCall(true)
                        .setRejectCall(true)
                        .setSkipCallLog(false)
                        .setSkipNotification(true)
                        .build()
                    runCatching { respondToCall(callDetails, response) }
                    CallNotificationManager.showBlockedCallNotification(
                        context = appContext,
                        number = number,
                        blockReason = appContext.getString(R.string.notif_blocked_reason_hidden),
                    )
                } else {
                    runCatching { respondToCall(callDetails, CallResponse.Builder().build()) }
                }
                return@execute
            }

            // 2. Exact system blacklist
            val isExactBlocked = if (userUnlocked) {
                runCatching {
                    BlockedNumberContract.canCurrentUserBlockNumbers(appContext) &&
                        BlockedNumberContract.isBlocked(appContext, number)
                }.getOrDefault(false)
            } else {
                false
            }

            // 3. Contacts whitelist check (saved contacts are never auto-blocked by smart rules)
            val isInContacts = if (!isExactBlocked && userUnlocked) {
                isNumberInContacts(appContext, number)
            } else {
                false
            }
            val contactWhitelisted = isInContacts && DialerPreferences.isWhitelistContactsEnabled(appContext)

            // 4. Custom prefix blocking
            val matchedPrefix = if (isExactBlocked || contactWhitelisted) {
                null
            } else {
                runCatching {
                    DialerPreferences.findMatchingBlockedPrefix(appContext, number)
                }.getOrNull()
            }

            // 5. Smart spam / scam / overseas / virtual-carrier rules (0ms local + cached online check)
            var smartBlockReason: String? = null
            if (!isExactBlocked && matchedPrefix == null && !contactWhitelisted) {
                val callerId = PhoneIntelligence.resolveCallerId(
                    context = appContext,
                    rawNumber = number,
                    isInContacts = isInContacts,
                )
                val isOfficial = callerId?.isVerified == true && !callerId.isUserTag
                if (!isOfficial) {
                    if (DialerPreferences.isBlockOverseasUnknownEnabled(appContext) &&
                        (callerId?.kind == CallerIdKind.OVERSEAS_RISK ||
                            PhoneIntelligence.isOverseasNumber(appContext, number))
                    ) {
                        smartBlockReason = appContext.getString(R.string.notif_blocked_reason_overseas)
                    } else if (DialerPreferences.isBlockVirtualCarrierEnabled(appContext) &&
                        callerId?.kind == CallerIdKind.VIRTUAL_CARRIER
                    ) {
                        smartBlockReason = appContext.getString(R.string.notif_blocked_reason_virtual)
                    } else if (DialerPreferences.isBlockSpamRulesEnabled(appContext) && callerId != null) {
                        val shouldBlockSpam = (callerId.isUserTag && callerId.isSpamOrRisk) ||
                            callerId.kind in setOf(
                                CallerIdKind.SPAM_PROMO,
                                CallerIdKind.SPAM_400,
                                CallerIdKind.SPAM_ONLINE,
                            )
                        if (shouldBlockSpam) {
                            smartBlockReason = callerId.label.ifBlank {
                                appContext.getString(R.string.notif_blocked_reason_spam)
                            }
                        }
                    }
                }
            }

            val isBlocked = isExactBlocked || matchedPrefix != null || smartBlockReason != null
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
                CallNotificationManager.showBlockedCallNotification(
                    context = appContext,
                    number = number,
                    matchedPrefix = matchedPrefix,
                    blockReason = smartBlockReason,
                )
            }
        }
    }

    private fun isNumberInContacts(context: Context, number: String): Boolean {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number),
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )?.use { cursor ->
                cursor.moveToFirst()
            } == true
        }.getOrDefault(false)
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()
    }
}
