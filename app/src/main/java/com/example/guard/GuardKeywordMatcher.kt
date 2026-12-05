package com.example.guard

import java.text.Normalizer
import java.util.Locale

/**
 * Tolerant keyword matching for incoming SMS and chat notifications.
 *
 * Handles Unicode normalization, zero-width characters, punctuation, emoji,
 * flexible whitespace and common chat abbreviations ("u", "r", "wru").
 */
object GuardKeywordMatcher {
    const val DEFAULT_KEYWORD = "where are you"

    private val ZERO_WIDTH = Regex("[\\u200B-\\u200D\\u2060\\uFEFF]")
    private val WHITESPACE = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}\\p{M}]+")
    private val MULTI_SPACE = Regex(" +")
    private val WHERE_YOU = Regex("\\bwhere (?:you|yu|ya)\\b")

    private val TOKEN_REPLACEMENTS = mapOf(
        "u" to "you",
        "r" to "are",
        "ur" to "your",
        "wru" to "where are you",
        "wryd" to "where are you",
    )

    fun parseKeywords(raw: String): List<String> {
        return raw
            .split(Regex("[,;|\\n\\r]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        var value = Normalizer.normalize(text, Normalizer.Form.NFKC)
        value = ZERO_WIDTH.replace(value, "")
        value = value.lowercase(Locale.ROOT)
        value = value.replace('\u2018', '\'').replace('\u2019', '\'')
        value = NON_WORD.replace(value, " ")
        value = WHITESPACE.replace(value, " ").trim()
        if (value.isEmpty()) return ""
        val tokens = value.split(' ').flatMap { token ->
            val mapped = TOKEN_REPLACEMENTS[token]
            if (mapped == null) listOf(token) else mapped.split(' ')
        }
        val expanded = MULTI_SPACE.replace(tokens.joinToString(" "), " ").trim()
        return WHERE_YOU.replace(expanded, "where are you")
    }

    /** Returns the configured keyword that matched, or null. */
    fun firstMatch(text: String, rawKeywords: String): String? {
        val normalizedText = normalize(text)
        if (normalizedText.isEmpty()) return null
        parseKeywords(rawKeywords).forEach { keyword ->
            val normalizedKeyword = normalize(keyword)
            if (normalizedKeyword.isNotEmpty() && phraseMatches(normalizedText, normalizedKeyword)) {
                return keyword
            }
        }
        return null
    }

    fun matches(text: String, rawKeywords: String): Boolean = firstMatch(text, rawKeywords) != null

    private fun phraseMatches(haystack: String, phrase: String): Boolean {
        if (containsWithBoundaries(haystack, phrase)) return true
        if (!phrase.contains(' ')) return false
        val compactPhrase = phrase.replace(" ", "")
        if (compactPhrase.length < 6) return false
        return haystack.replace(" ", "").contains(compactPhrase)
    }

    private fun containsWithBoundaries(haystack: String, phrase: String): Boolean {
        var index = haystack.indexOf(phrase)
        while (index >= 0) {
            val before = if (index == 0) null else haystack[index - 1]
            val afterIndex = index + phrase.length
            val after = if (afterIndex >= haystack.length) null else haystack[afterIndex]
            if (!isWordChar(before) && !isWordChar(after)) return true
            index = haystack.indexOf(phrase, index + 1)
        }
        return false
    }

    private fun isWordChar(char: Char?): Boolean {
        if (char == null) return false
        if (char.isLetterOrDigit()) return true
        val type = Character.getType(char)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }
}
