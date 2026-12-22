package org.avium.dialer.data

import android.icu.text.Transliterator
import android.telephony.PhoneNumberUtils
import java.text.Normalizer
import java.util.Locale

object T9Matcher {

    private data class ScoredMatch(
        val score: Int,
        val match: T9Match,
    )

    private val hanToLatin: Transliterator? by lazy {
        runCatching {
            Transliterator.getInstance("Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC")
        }.getOrNull()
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
            val transliterated = transliterateForT9(contact.displayName)
            val nameT9 = toT9Digits(transliterated)
            val initialsT9 = toT9Initials(transliterated)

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
            val transliteratedName = entry.cachedName?.let { transliterateForT9(it) }.orEmpty()
            val nameT9 = toT9Digits(transliteratedName)
            val initialsT9 = toT9Initials(transliteratedName)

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
        val transliterated = transliterateForT9(trimmed).trim()
        return transliterated.ifEmpty { trimmed }.uppercase(Locale.US)
    }

    fun sortInitialFor(displayName: String): String {
        val key = sortKeyFor(displayName)
        val first = key.firstOrNull { it.isLetterOrDigit() } ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }
}
