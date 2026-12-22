package org.avium.dialer.data

import android.content.Context
import android.provider.Settings
import org.avium.dialer.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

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
    private const val KEY_BLOCKED_PREFIXES = "blocked_number_prefixes"
    private const val KEY_WHITELIST_CONTACTS = "spam_whitelist_contacts"
    private const val KEY_BLOCK_SPAM_RULES = "spam_block_rules_enabled"
    private const val KEY_BLOCK_OVERSEAS_UNKNOWN = "spam_block_overseas_unknown"
    private const val KEY_BLOCK_VIRTUAL_CARRIER = "spam_block_virtual_carrier"
    private const val KEY_BLOCK_HIDDEN_UNKNOWN = "spam_block_hidden_unknown"
    private const val KEY_ONLINE_LOOKUP_ENABLED = "online_lookup_enabled"
    private const val KEY_CUSTOM_NUMBER_TAGS = "custom_number_tags"
    private const val KEY_HLR_GEO_CACHE = "hlr_geo_cache_json"
    private const val KEY_ONLINE_CALLER_ID_CACHE = "online_caller_id_cache_json"
    private const val MAX_HLR_CACHE_ENTRIES = 1000
    private const val MAX_ONLINE_CALLER_ID_ENTRIES = 500
    private const val ONLINE_CALLER_ID_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val ONLINE_CALLER_ID_NEGATIVE_TTL_MS = 24L * 60L * 60L * 1000L
    const val MAX_QUICK_REPLIES = 10

    data class HlrGeoEntry(
        val province: String,
        val city: String,
        val sp: String,
    )

    data class OnlineCallerIdEntry(
        val label: String,
        val kindName: String,
        val reportCount: Int = 0,
        val timestampMillis: Long = 0L,
    )

    private val tagsLock = Any()
    @Volatile
    private var tagsLoaded = false
    private val tagsCache = ConcurrentHashMap<String, UserNumberTag>()

    private val hlrLock = Any()
    @Volatile
    private var hlrLoaded = false
    private val hlrCache = ConcurrentHashMap<String, HlrGeoEntry>()

    private val callerIdLock = Any()
    @Volatile
    private var callerIdLoaded = false
    private val onlineCallerIdCache = ConcurrentHashMap<String, OnlineCallerIdEntry>()
    const val MIN_BLOCKED_PREFIX_LENGTH = 3
    const val MAX_BLOCKED_PREFIX_LENGTH = 12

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

    fun normalizePrefix(raw: String): String =
        raw.filter { it.isDigit() }.take(MAX_BLOCKED_PREFIX_LENGTH)

    fun normalizeNumberForPrefixMatch(rawNumber: String): String {
        val trimmed = rawNumber.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            trimmed.startsWith("+86") && digits.length > 2 -> digits.substring(2)
            digits.startsWith("0086") && digits.length > 4 -> digits.substring(4)
            else -> digits
        }
    }

    fun getBlockedPrefixes(context: Context): Set<String> {
        val stored = prefs(context).getStringSet(KEY_BLOCKED_PREFIXES, emptySet()).orEmpty()
        return stored
            .map { normalizePrefix(it) }
            .filter { it.length >= MIN_BLOCKED_PREFIX_LENGTH }
            .toSortedSet()
    }

    fun addBlockedPrefix(context: Context, rawPrefix: String): Boolean {
        val normalized = normalizePrefix(rawPrefix)
        if (normalized.length < MIN_BLOCKED_PREFIX_LENGTH) return false
        val updated = HashSet(getBlockedPrefixes(context))
        if (!updated.add(normalized)) return false
        prefs(context).edit().putStringSet(KEY_BLOCKED_PREFIXES, updated).apply()
        return true
    }

    fun removeBlockedPrefix(context: Context, prefix: String): Boolean {
        val normalized = normalizePrefix(prefix)
        val updated = HashSet(getBlockedPrefixes(context))
        val removed = updated.remove(normalized) || updated.remove(prefix)
        if (!removed) return false
        prefs(context).edit().putStringSet(KEY_BLOCKED_PREFIXES, updated).apply()
        return true
    }

    fun findMatchingBlockedPrefix(context: Context, rawNumber: String): String? {
        val normalized = normalizeNumberForPrefixMatch(rawNumber)
        if (normalized.isEmpty()) return null
        val prefixes = getBlockedPrefixes(context)
        if (prefixes.isEmpty()) return null
        val trimmed = rawNumber.trim()
        val strippedIntl86 = trimmed.startsWith("+86") ||
            trimmed.filter { it.isDigit() }.startsWith("0086")
        val domesticCandidate = if (strippedIntl86 &&
            !normalized.startsWith("0") &&
            !normalized.startsWith("1")
        ) {
            "0$normalized"
        } else {
            null
        }
        return prefixes
            .sortedByDescending { it.length }
            .firstOrNull { prefix ->
                prefix.length >= MIN_BLOCKED_PREFIX_LENGTH &&
                    (normalized.startsWith(prefix) ||
                        (domesticCandidate != null && domesticCandidate.startsWith(prefix)))
            }
    }

    // Spam protection & online lookup toggles
    fun isWhitelistContactsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WHITELIST_CONTACTS, true)

    fun setWhitelistContactsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WHITELIST_CONTACTS, enabled).apply()
    }

    fun isBlockSpamRulesEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_SPAM_RULES, false)

    fun setBlockSpamRulesEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_SPAM_RULES, enabled).apply()
    }

    fun isBlockOverseasUnknownEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_OVERSEAS_UNKNOWN, false)

    fun setBlockOverseasUnknownEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_OVERSEAS_UNKNOWN, enabled).apply()
    }

    fun isBlockVirtualCarrierEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_VIRTUAL_CARRIER, false)

    fun setBlockVirtualCarrierEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_VIRTUAL_CARRIER, enabled).apply()
    }

    fun isBlockHiddenUnknownEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_HIDDEN_UNKNOWN, false)

    fun setBlockHiddenUnknownEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_HIDDEN_UNKNOWN, enabled).apply()
    }

    fun isOnlineLookupEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ONLINE_LOOKUP_ENABLED, true)

    fun setOnlineLookupEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ONLINE_LOOKUP_ENABLED, enabled).apply()
    }

    // Canonical key for custom number tags
    fun canonicalTagKey(rawNumber: String): String {
        val trimmed = rawNumber.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            trimmed.startsWith("+86") && digits.length > 2 -> digits.substring(2)
            digits.startsWith("0086") && digits.length > 4 -> digits.substring(4)
            trimmed.startsWith("+") -> "+$digits"
            else -> digits
        }
    }

    private fun ensureTagsLoaded(context: Context) {
        if (tagsLoaded) return
        synchronized(tagsLock) {
            if (tagsLoaded) return
            val raw = prefs(context).getString(KEY_CUSTOM_NUMBER_TAGS, null)
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optJSONObject(k)
                        if (v != null) {
                            val label = v.optString("l").trim()
                            val spam = v.optBoolean("s", false)
                            if (label.isNotEmpty()) {
                                tagsCache[k] = UserNumberTag(label = label, isSpam = spam)
                            }
                        } else {
                            val legacy = obj.optString(k).trim()
                            if (legacy.isNotEmpty()) {
                                tagsCache[k] = UserNumberTag(label = legacy, isSpam = false)
                            }
                        }
                    }
                }
            }
            tagsLoaded = true
        }
    }

    private fun persistTags(context: Context) {
        val obj = JSONObject()
        for ((k, v) in tagsCache) {
            obj.put(k, JSONObject().put("l", v.label).put("s", v.isSpam))
        }
        prefs(context).edit().putString(KEY_CUSTOM_NUMBER_TAGS, obj.toString()).apply()
    }

    fun getCustomNumberTag(context: Context, rawNumber: String): UserNumberTag? {
        val key = canonicalTagKey(rawNumber)
        if (key.isEmpty()) return null
        ensureTagsLoaded(context)
        return tagsCache[key]
    }

    fun setCustomNumberTag(context: Context, rawNumber: String, label: String, isSpam: Boolean): Boolean {
        val key = canonicalTagKey(rawNumber)
        val clean = label.trim().take(24)
        if (key.isEmpty() || clean.isEmpty()) return false
        ensureTagsLoaded(context)
        synchronized(tagsLock) {
            tagsCache[key] = UserNumberTag(label = clean, isSpam = isSpam)
            persistTags(context)
        }
        return true
    }

    fun clearCustomNumberTag(context: Context, rawNumber: String): Boolean {
        val key = canonicalTagKey(rawNumber)
        if (key.isEmpty()) return false
        ensureTagsLoaded(context)
        synchronized(tagsLock) {
            val removed = tagsCache.remove(key) != null
            if (removed) persistTags(context)
            return removed
        }
    }

    // 7-digit HLR attribution cache (capped at 1000 entries)
    private fun ensureHlrLoaded(context: Context) {
        if (hlrLoaded) return
        synchronized(hlrLock) {
            if (hlrLoaded) return
            val raw = prefs(context).getString(KEY_HLR_GEO_CACHE, null)
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optJSONObject(k) ?: continue
                        hlrCache[k] = HlrGeoEntry(
                            province = v.optString("p"),
                            city = v.optString("c"),
                            sp = v.optString("s"),
                        )
                    }
                }
            }
            hlrLoaded = true
        }
    }

    fun getCachedHlrGeo(context: Context, prefix7: String): HlrGeoEntry? {
        if (prefix7.length != 7) return null
        ensureHlrLoaded(context)
        return hlrCache[prefix7]
    }

    fun putCachedHlrGeo(context: Context, prefix7: String, entry: HlrGeoEntry) {
        if (prefix7.length != 7) return
        ensureHlrLoaded(context)
        synchronized(hlrLock) {
            if (hlrCache.size >= MAX_HLR_CACHE_ENTRIES && !hlrCache.containsKey(prefix7)) {
                val iter = hlrCache.keys.iterator()
                var drop = (hlrCache.size - MAX_HLR_CACHE_ENTRIES) + 50
                while (iter.hasNext() && drop > 0) {
                    iter.next()
                    iter.remove()
                    drop--
                }
            }
            hlrCache[prefix7] = entry
            val obj = JSONObject()
            for ((k, v) in hlrCache) {
                obj.put(k, JSONObject().put("p", v.province).put("c", v.city).put("s", v.sp))
            }
            prefs(context).edit().putString(KEY_HLR_GEO_CACHE, obj.toString()).apply()
        }
    }

    // Online unknown-number caller-ID cache (capped at 500 entries, 7-day positive TTL / 24h negative TTL)
    private fun ensureOnlineCallerIdLoaded(context: Context) {
        if (callerIdLoaded) return
        synchronized(callerIdLock) {
            if (callerIdLoaded) return
            val raw = prefs(context).getString(KEY_ONLINE_CALLER_ID_CACHE, null)
            val now = System.currentTimeMillis()
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optJSONObject(k) ?: continue
                        val ts = v.optLong("t", 0L)
                        val lbl = v.optString("l")
                        val ttl = if (lbl.isNotBlank()) ONLINE_CALLER_ID_TTL_MS else ONLINE_CALLER_ID_NEGATIVE_TTL_MS
                        if (ts > 0L && now - ts <= ttl) {
                            onlineCallerIdCache[k] = OnlineCallerIdEntry(
                                label = lbl,
                                kindName = v.optString("k"),
                                reportCount = v.optInt("r", 0),
                                timestampMillis = ts,
                            )
                        }
                    }
                }
            }
            callerIdLoaded = true
        }
    }

    fun getCachedOnlineCallerId(context: Context, canonicalNumber: String): OnlineCallerIdEntry? {
        if (canonicalNumber.length < 7) return null
        ensureOnlineCallerIdLoaded(context)
        val entry = onlineCallerIdCache[canonicalNumber] ?: return null
        val now = System.currentTimeMillis()
        val ttl = if (entry.label.isNotBlank()) ONLINE_CALLER_ID_TTL_MS else ONLINE_CALLER_ID_NEGATIVE_TTL_MS
        if (entry.timestampMillis <= 0L || now - entry.timestampMillis > ttl) {
            onlineCallerIdCache.remove(canonicalNumber)
            return null
        }
        return entry
    }

    fun putCachedOnlineCallerId(context: Context, canonicalNumber: String, entry: OnlineCallerIdEntry) {
        if (canonicalNumber.length < 7) return
        ensureOnlineCallerIdLoaded(context)
        synchronized(callerIdLock) {
            if (onlineCallerIdCache.size >= MAX_ONLINE_CALLER_ID_ENTRIES &&
                !onlineCallerIdCache.containsKey(canonicalNumber)
            ) {
                val oldest = onlineCallerIdCache.entries
                    .sortedBy { it.value.timestampMillis }
                    .take(50)
                for (o in oldest) {
                    onlineCallerIdCache.remove(o.key)
                }
            }
            onlineCallerIdCache[canonicalNumber] = entry
            val obj = JSONObject()
            for ((k, v) in onlineCallerIdCache) {
                obj.put(
                    k,
                    JSONObject()
                        .put("l", v.label)
                        .put("k", v.kindName)
                        .put("r", v.reportCount)
                        .put("t", v.timestampMillis),
                )
            }
            prefs(context).edit().putString(KEY_ONLINE_CALLER_ID_CACHE, obj.toString()).apply()
        }
    }
}
