package org.avium.dialer.data

import android.icu.text.Transliterator
import android.telephony.PhoneNumberUtils
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object T9Matcher {

    private data class ScoredMatch(
        val score: Int,
        val match: T9Match,
    )

    private data class CachedNameKeys(
        val transliterated: String,
        val pinyinFullLower: String,
        val pinyinInitialsLower: String,
        val nameT9: String,
        val initialsT9: String,
    )

    private const val MAX_CACHE_SIZE = 4000
    private val nameKeyCache = ConcurrentHashMap<String, CachedNameKeys>()

    private val hanToLatin: Transliterator? by lazy {
        runCatching {
            Transliterator.getInstance("Han-Latin/Names; NFD; [:Nonspacing Mark:] Remove; NFC")
        }.getOrNull() ?: runCatching {
            Transliterator.getInstance("Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC")
        }.getOrNull()
    }

    fun warmUpCache(names: Iterable<String>) {
        for (name in names) {
            if (name.isNotBlank()) {
                keysFor(name)
            }
        }
    }

    fun normalizeChinaPhoneDigits(number: String): String {
        val trimmed = number.trim()
        var digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        digits = when {
            trimmed.startsWith("+86") && digits.length > 2 -> digits.substring(2)
            digits.startsWith("0086") && digits.length > 4 -> digits.substring(4)
            digits.startsWith("86") && digits.length >= 12 -> digits.substring(2)
            else -> digits
        }
        // Strip domestic China landline trunk '0' (e.g. 01012345678 -> 1012345678, 075587654321 -> 75587654321)
        if (digits.length in 10..12 && digits.startsWith("0") && !digits.startsWith("00")) {
            digits = digits.substring(1)
        }
        return digits
    }

    fun matchesTextQuery(
        displayName: String?,
        rawNumbers: Iterable<String>,
        rawQuery: String,
        extraText: String? = null,
    ): Boolean {
        val q = rawQuery.trim()
        if (q.isEmpty()) return true
        if (!displayName.isNullOrBlank() && displayName.contains(q, ignoreCase = true)) {
            return true
        }
        if (!extraText.isNullOrBlank() && extraText.contains(q, ignoreCase = true)) {
            return true
        }
        val queryDigits = q.filter { it.isDigit() }
        for (num in rawNumbers) {
            if (num.isBlank()) continue
            if (num.contains(q, ignoreCase = true)) return true
            if (queryDigits.isNotEmpty() && num.filter { it.isDigit() }.contains(queryDigits)) {
                return true
            }
        }
        if (!displayName.isNullOrBlank()) {
            val qAlphaNum = q.filter { it.isLetterOrDigit() }.lowercase(Locale.US)
            if (qAlphaNum.isNotEmpty() && qAlphaNum.any { it in 'a'..'z' }) {
                val keys = keysFor(displayName)
                if (keys.pinyinInitialsLower.contains(qAlphaNum) ||
                    keys.pinyinFullLower.contains(qAlphaNum)
                ) {
                    return true
                }
            }
        }
        return false
    }

    fun match(
        rawQuery: String,
        contacts: List<ContactItem>,
        callLogs: List<CallLogEntry>,
        maxResults: Int = 8,
    ): List<T9Match> {
        val query = rawQuery.filter { it.isDigit() || it == '*' || it == '#' || it == '+' }
        if (query.isEmpty()) return emptyList()
        val digitsOnly = query.filter { it.isDigit() }
        val countryIso = Locale.getDefault().country

        val seenNumbers = HashSet<String>()
        val scored = ArrayList<ScoredMatch>()

        for (contact in contacts) {
            val keys = keysFor(contact.displayName)
            val nameT9 = keys.nameT9
            val initialsT9 = keys.initialsT9

            val nameMatchScore = when {
                digitsOnly.isNotEmpty() && initialsT9.startsWith(digitsOnly) -> 100
                digitsOnly.isNotEmpty() && nameT9.startsWith(digitsOnly) -> 90
                digitsOnly.isNotEmpty() && nameT9.contains(digitsOnly) -> 70
                else -> 0
            }

            var bestNum = contact.primaryNumber
            var bestFormatted = contact.formattedPrimaryNumber
            var bestNumScore = 0
            val candidateNumbers = contact.allNumbers.ifEmpty { listOf(contact.primaryNumber) }
            for (candidate in candidateNumbers) {
                if (candidate.isBlank()) continue
                val normalizedNum = normalizeForMatch(candidate)
                val numIndex = if (digitsOnly.isNotEmpty()) normalizedNum.indexOf(digitsOnly) else -1
                val score = when {
                    numIndex == 0 -> 95
                    numIndex > 0 -> 80
                    candidate.contains(query, ignoreCase = true) -> 75
                    else -> 0
                }
                if (score > bestNumScore) {
                    bestNumScore = score
                    bestNum = candidate
                    bestFormatted = if (candidate == contact.primaryNumber) {
                        contact.formattedPrimaryNumber
                    } else {
                        runCatching { PhoneNumberUtils.formatNumber(candidate, countryIso) ?: candidate }
                            .getOrDefault(candidate)
                    }
                }
            }

            val bestScore = maxOf(nameMatchScore, bestNumScore)
            if (bestScore > 0) {
                val dedupeKey = normalizeForMatch(bestNum).ifEmpty { bestNum }
                if (seenNumbers.add(dedupeKey)) {
                    val range = findRangeInFormatted(bestFormatted, digitsOnly)
                    scored.add(
                        ScoredMatch(
                            score = bestScore + if (contact.isStarred) 8 else 0,
                            match = T9Match(
                                id = "c_${contact.id}_$dedupeKey",
                                displayName = contact.displayName,
                                number = bestNum,
                                formattedNumber = bestFormatted,
                                photoUri = contact.photoUri,
                                matchedNumberRange = range,
                                isFromContacts = true,
                            ),
                        ),
                    )
                }
            }
        }

        for (entry in callLogs) {
            if (!entry.hasCallableNumber) continue
            val normalizedNum = normalizeForMatch(entry.number)
            val dedupeKey = normalizedNum.ifEmpty { entry.number }
            if (seenNumbers.contains(dedupeKey)) continue

            val numIndex = if (digitsOnly.isNotEmpty()) normalizedNum.indexOf(digitsOnly) else -1
            val cachedKeys = entry.cachedName?.let { keysFor(it) }
            val nameT9 = cachedKeys?.nameT9.orEmpty()
            val initialsT9 = cachedKeys?.initialsT9.orEmpty()

            val score = when {
                numIndex == 0 -> 65
                numIndex > 0 -> 55
                digitsOnly.isNotEmpty() && initialsT9.startsWith(digitsOnly) -> 52
                digitsOnly.isNotEmpty() && nameT9.contains(digitsOnly) -> 50
                entry.number.contains(query, ignoreCase = true) -> 45
                else -> 0
            }

            if (score > 0 && seenNumbers.add(dedupeKey)) {
                val range = findRangeInFormatted(entry.formattedNumber, digitsOnly)
                scored.add(
                    ScoredMatch(
                        score = score,
                        match = T9Match(
                            id = "r_${entry.id}",
                            displayName = entry.displayTitle,
                            number = entry.number,
                            formattedNumber = entry.formattedNumber,
                            photoUri = entry.photoUri,
                            matchedNumberRange = range,
                            isFromContacts = false,
                        ),
                    ),
                )
            }
        }

        return scored
            .sortedByDescending { it.score }
            .take(maxResults)
            .map { it.match }
    }

    private fun keysFor(text: String): CachedNameKeys {
        nameKeyCache[text]?.let { return it }
        val transliterated = transliterateForT9(text)
        val fullSb = StringBuilder(transliterated.length)
        val initSb = StringBuilder()
        var atBoundary = true
        for (ch in transliterated) {
            if (ch.isWhitespace() || ch == '-' || ch == '_' || ch == '\'' || ch == '.') {
                atBoundary = true
            } else if (ch.isLetterOrDigit()) {
                val lower = ch.lowercaseChar()
                fullSb.append(lower)
                if (atBoundary) {
                    initSb.append(lower)
                    atBoundary = false
                }
            }
        }
        val computed = CachedNameKeys(
            transliterated = transliterated,
            pinyinFullLower = fullSb.toString(),
            pinyinInitialsLower = initSb.toString(),
            nameT9 = toT9Digits(transliterated),
            initialsT9 = toT9Initials(transliterated),
        )
        if (nameKeyCache.size >= MAX_CACHE_SIZE) {
            nameKeyCache.clear()
        }
        nameKeyCache[text] = computed
        return computed
    }

    private fun transliterateForT9(text: String): String {
        if (text.isEmpty()) return ""
        val hasNonAscii = text.any { it.code > 127 }
        if (!hasNonAscii) return text
        val transliterated = hanToLatin?.let { tr ->
            runCatching { tr.transliterate(text) }.getOrNull()
        }
        if (!transliterated.isNullOrEmpty()) return transliterated
        return runCatching {
            Normalizer.normalize(text, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        }.getOrDefault(text)
    }

    private fun normalizeForMatch(number: String): String =
        number.filter { it.isDigit() }

    private fun toT9Digits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val digit = charToT9Digit(ch)
            if (digit != null) sb.append(digit)
        }
        return sb.toString()
    }

    private fun toT9Initials(text: String): String {
        val sb = StringBuilder()
        var atBoundary = true
        for (ch in text) {
            if (ch.isWhitespace() || ch == '-' || ch == '_' || ch == '\'' || ch == '.') {
                atBoundary = true
            } else if (atBoundary) {
                charToT9Digit(ch)?.let { sb.append(it) }
                atBoundary = false
            }
        }
        return sb.toString()
    }

    private fun charToT9Digit(ch: Char): Char? = when (ch.uppercaseChar()) {
        in '0'..'9' -> ch
        'A', 'B', 'C' -> '2'
        'D', 'E', 'F' -> '3'
        'G', 'H', 'I' -> '4'
        'J', 'K', 'L' -> '5'
        'M', 'N', 'O' -> '6'
        'P', 'Q', 'R', 'S' -> '7'
        'T', 'U', 'V' -> '8'
        'W', 'X', 'Y', 'Z' -> '9'
        else -> null
    }

    private fun findRangeInFormatted(formatted: String, digitsQuery: String): IntRange? {
        if (digitsQuery.isEmpty() || formatted.isEmpty()) return null
        val digitPositions = ArrayList<Int>(formatted.length)
        val digitsBuilder = StringBuilder(formatted.length)
        formatted.forEachIndexed { idx, ch ->
            if (ch.isDigit()) {
                digitPositions.add(idx)
                digitsBuilder.append(ch)
            }
        }
        val matchStart = digitsBuilder.indexOf(digitsQuery)
        if (matchStart < 0) return null
        val startIdx = digitPositions[matchStart]
        val endIdx = digitPositions[matchStart + digitsQuery.length - 1]
        return startIdx..endIdx
    }

    fun sortKeyFor(displayName: String): String {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) return "~"
        val transliterated = keysFor(trimmed).transliterated.trim()
        return transliterated.ifEmpty { trimmed }.uppercase(Locale.US)
    }

    fun sortInitialFor(displayName: String): String {
        val key = sortKeyFor(displayName)
        val first = key.firstOrNull { it.isLetterOrDigit() } ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }
}
