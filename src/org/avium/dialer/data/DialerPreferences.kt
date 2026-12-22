package org.avium.dialer.data

import android.content.Context
import android.provider.Settings
import org.avium.dialer.R
import org.json.JSONArray

object DialerPreferences {

    private const val PREFS_NAME = "avium_dialer_prefs"
    private const val KEY_DIALPAD_TONES = "dialpad_tones_enabled"
    private const val KEY_VIDEO_CRBT_ENABLED = "video_crbt_enabled"
    private const val KEY_VIDEO_CRBT_TIP_SHOWN = "video_crbt_tip_shown"
    private const val KEY_BLOCKED_NOTIFY_ENABLED = "blocked_call_notify_enabled"
    private const val KEY_LAST_NOTIFIED_BLOCKED_CALL_ID = "last_notified_blocked_call_id"
    private const val KEY_SHOW_DURATION_ON_RECENTS = "show_duration_on_recents"
    private const val KEY_AUTO_RECORD_ENABLED = "auto_call_record_enabled"
    private const val KEY_QUICK_REPLY_PREFIX = "quick_reply_"
    private const val KEY_QUICK_REPLIES_JSON = "quick_replies_json"
    const val MAX_QUICK_REPLIES = 10

    private val DEFAULT_QUICK_REPLY_RES = intArrayOf(
        R.string.quick_reply_1,
        R.string.quick_reply_2,
        R.string.quick_reply_3,
        R.string.quick_reply_4,
    )

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isDialpadTonesEnabled(context: Context): Boolean {
        val sp = prefs(context)
        if (sp.contains(KEY_DIALPAD_TONES)) {
            return sp.getBoolean(KEY_DIALPAD_TONES, true)
        }
        return runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.DTMF_TONE_WHEN_DIALING,
                1,
            ) == 1
        }.getOrDefault(true)
    }

    fun setDialpadTonesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DIALPAD_TONES, enabled).apply()
    }

    fun isVideoCrbtEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VIDEO_CRBT_ENABLED, true)

    fun setVideoCrbtEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_VIDEO_CRBT_ENABLED, enabled)
            .putBoolean(KEY_VIDEO_CRBT_TIP_SHOWN, true)
            .apply()
    }

    fun hasShownVideoCrbtTip(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VIDEO_CRBT_TIP_SHOWN, false)

    fun markVideoCrbtTipShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_VIDEO_CRBT_TIP_SHOWN, true).apply()
    }

    fun isBlockedCallNotifyEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCKED_NOTIFY_ENABLED, true)

    fun setBlockedCallNotifyEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCKED_NOTIFY_ENABLED, enabled).apply()
    }

    fun getLastNotifiedBlockedCallId(context: Context): Long =
        prefs(context).getLong(KEY_LAST_NOTIFIED_BLOCKED_CALL_ID, -1L)

    fun setLastNotifiedBlockedCallId(context: Context, id: Long) {
        prefs(context).edit().putLong(KEY_LAST_NOTIFIED_BLOCKED_CALL_ID, id).apply()
    }

    fun isShowDurationOnRecentsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_DURATION_ON_RECENTS, false)

    fun setShowDurationOnRecentsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_DURATION_ON_RECENTS, enabled).apply()
    }

    fun isAutoRecordEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_RECORD_ENABLED, false)

    fun setAutoRecordEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_RECORD_ENABLED, enabled).apply()
    }

    fun getQuickReplyMessages(context: Context): List<String> {
        val sp = prefs(context)
        val rawJson = sp.getString(KEY_QUICK_REPLIES_JSON, null)
        if (!rawJson.isNullOrBlank()) {
            val parsed = runCatching {
                val arr = JSONArray(rawJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i).trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        return DEFAULT_QUICK_REPLY_RES.mapIndexed { idx, resId ->
            sp.getString("$KEY_QUICK_REPLY_PREFIX$idx", null)
                ?.takeIf { it.isNotBlank() }
                ?: context.getString(resId)
        }
    }

    private fun saveQuickReplyList(context: Context, messages: List<String>) {
        val arr = JSONArray()
        messages.forEach { arr.put(it) }
        prefs(context).edit().putString(KEY_QUICK_REPLIES_JSON, arr.toString()).apply()
    }

    fun addQuickReplyMessage(context: Context, message: String): Boolean {
        val trimmed = message.trim().take(120)
        if (trimmed.isEmpty()) return false
        val current = getQuickReplyMessages(context).toMutableList()
        if (current.size >= MAX_QUICK_REPLIES) return false
        current.add(trimmed)
        saveQuickReplyList(context, current)
        return true
    }

    fun setQuickReplyMessage(context: Context, index: Int, message: String) {
        val current = getQuickReplyMessages(context).toMutableList()
        if (index !in current.indices) return
        val trimmed = message.trim().take(120)
        if (trimmed.isEmpty()) {
            if (current.size > 1) {
                current.removeAt(index)
                saveQuickReplyList(context, current)
            }
            return
        }
        current[index] = trimmed
        saveQuickReplyList(context, current)
    }

    fun removeQuickReplyMessage(context: Context, index: Int): Boolean {
        val current = getQuickReplyMessages(context).toMutableList()
        if (index !in current.indices || current.size <= 1) return false
        current.removeAt(index)
        saveQuickReplyList(context, current)
        return true
    }

    fun resetQuickReplyMessages(context: Context) {
        val editor = prefs(context).edit().remove(KEY_QUICK_REPLIES_JSON)
        for (idx in DEFAULT_QUICK_REPLY_RES.indices) {
            editor.remove("$KEY_QUICK_REPLY_PREFIX$idx")
        }
        editor.apply()
    }
}
