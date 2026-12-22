package org.avium.dialer.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.text.format.DateFormat
import org.avium.dialer.R
import org.avium.dialer.data.DateBucket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CallFormatting {

    fun formatCallTimestamp(context: Context, millis: Long, bucket: DateBucket): String {
        if (millis <= 0L) return ""
        val date = Date(millis)
        val timeStr = DateFormat.getTimeFormat(context).format(date)
        return when (bucket) {
            DateBucket.TODAY -> timeStr
            DateBucket.YESTERDAY -> "${context.getString(R.string.section_yesterday)} $timeStr"
            DateBucket.EARLIER -> {
                val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd")
                val dayStr = SimpleDateFormat(pattern, Locale.getDefault()).format(date)
                "$dayStr $timeStr"
            }
        }
    }

    fun formatFullDateTime(context: Context, millis: Long): String {
        if (millis <= 0L) return ""
        val date = Date(millis)
        val d = DateFormat.getMediumDateFormat(context).format(date)
        val t = DateFormat.getTimeFormat(context).format(date)
        return "$d $t"
    }

    fun formatDuration(context: Context, seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> context.getString(R.string.duration_hours_minutes, h, m)
            m > 0 -> context.getString(R.string.duration_minutes_seconds, m, s)
            else -> context.getString(R.string.duration_seconds, s)
        }
    }

    fun formatChronometer(elapsedMillis: Long): String {
        val totalSec = (elapsedMillis / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun callTypeLabel(context: Context, callType: Int): String = when (callType) {
        CallLog.Calls.INCOMING_TYPE -> context.getString(R.string.call_type_incoming)
        CallLog.Calls.OUTGOING_TYPE -> context.getString(R.string.call_type_outgoing)
        CallLog.Calls.MISSED_TYPE -> context.getString(R.string.call_type_missed)
        CallLog.Calls.REJECTED_TYPE -> context.getString(R.string.call_type_rejected)
        CallLog.Calls.BLOCKED_TYPE -> context.getString(R.string.call_type_blocked)
        CallLog.Calls.VOICEMAIL_TYPE -> context.getString(R.string.call_type_voicemail)
        else -> context.getString(R.string.call_type_incoming)
    }

    fun copyToClipboard(context: Context, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("phone_number", text))
    }

    fun readClipboardPhoneText(context: Context): String? = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val text = clip.getItemAt(0)?.coerceToText(context)?.toString() ?: return null
        text.filter { it.isDigit() || it in setOf('+', '*', '#', '-') }.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun openSms(context: Context, number: String) {
        if (number.isBlank()) return
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(intent) }
    }

    fun openAddContact(context: Context, number: String) {
        val intent = Intent(Intent.ACTION_INSERT_OR_EDIT).apply {
            type = ContactsContract.Contacts.CONTENT_ITEM_TYPE
            if (number.isNotBlank()) {
                putExtra(ContactsContract.Intents.Insert.PHONE, number)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(intent) }
    }

    fun openContactDetail(context: Context, lookupUri: String) {
        if (lookupUri.isBlank()) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(lookupUri)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(intent) }
    }
}
