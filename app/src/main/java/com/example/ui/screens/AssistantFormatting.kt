package com.example.ui.screens

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

private val CODE_FENCE = Regex("```[A-Za-z0-9_+-]*\\n?")
private val BR_TAG = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val HR_LINE = Regex("^\\s*([-*_]\\s*){3,}$")
private val HEADING = Regex("^\\s{0,3}#{1,6}\\s*")
private val TRAILING_HASH = Regex("\\s+#+\\s*$")
private val QUOTE = Regex("^\\s*>\\s?")
private val BULLET = Regex("^(\\s*)[-*+•]\\s+(.*)$")
private val NUMBERED = Regex("^(\\s*\\d+[.)])\\s+(.*)$")
private val STRAY_STAR = Regex("[ \\t]*\\*[ \\t]*")
private val MULTI_SPACE = Regex("[ \\t]{2,}")
private val INLINE_TOKEN = Regex(
    "!\\[([^\\]]*)]\\(([^)\\s]*)\\)" +
        "|\\[([^\\]]+)]\\(([^)\\s]*)\\)" +
        "|\\*\\*(.+?)\\*\\*" +
        "|__(.+?)__" +
        "|(?<!\\*)\\*(?!\\s)(.+?)(?<!\\s)\\*(?!\\*)" +
        "|(?<![A-Za-z0-9])_(?!\\s)(.+?)(?<!\\s)_(?![A-Za-z0-9])" +
        "|~~(.+?)~~" +
        "|`([^`\\n]+)`"
)

private data class AssistantLine(
    val prefix: String,
    val inline: String,
    val heading: Boolean = false,
    val blank: Boolean = false,
)

private fun cleanStray(text: String): String =
    text.replace("**", "")
        .replace("`", "")
        .replace(STRAY_STAR, " ")
        .replace(MULTI_SPACE, " ")

private fun parseAssistantLines(markdown: String): List<AssistantLine> {
    val source = markdown
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(CODE_FENCE, "")
        .replace(BR_TAG, "\n")
    val parsed = mutableListOf<AssistantLine>()
    for (raw in source.split('\n')) {
        val line = raw.trimEnd()
        if (line.isBlank()) {
            parsed.add(AssistantLine("", "", blank = true))
            continue
        }
        if (HR_LINE.matches(line)) continue
        val isHeading = HEADING.containsMatchIn(line)
        var working = HEADING.replace(line, "").trim()
        working = TRAILING_HASH.replace(working, "")
        working = QUOTE.replace(working, "")
        val bullet = BULLET.matchEntire(working)
        if (bullet != null) {
            parsed.add(
                AssistantLine(
                    prefix = bullet.groupValues[1] + "• ",
                    inline = bullet.groupValues[2],
                )
            )
            continue
        }
        val numbered = NUMBERED.matchEntire(working)
        if (numbered != null) {
            parsed.add(
                AssistantLine(
                    prefix = numbered.groupValues[1] + " ",
                    inline = numbered.groupValues[2],
                )
            )
            continue
        }
        parsed.add(AssistantLine("", working, heading = isHeading))
    }
    return parsed
}

private fun AnnotatedString.Builder.appendInline(text: String) {
    val matches = INLINE_TOKEN.findAll(text)
    if (!matches.any()) {
        append(cleanStray(text).trim())
        return
    }
    var cursor = 0
    for (match in INLINE_TOKEN.findAll(text)) {
        if (match.range.first > cursor) {
            var plain = cleanStray(text.substring(cursor, match.range.first))
            if (cursor == 0) plain = plain.trimStart()
            append(plain)
        }
        val groups = match.groups
        when {
            groups[1] != null -> append(match.groupValues[1])
            groups[3] != null -> {
                val label = match.groupValues[3]
                val url = match.groupValues[4]
                append(if (url.isNotEmpty()) "$label ($url)" else label)
            }
            groups[5] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(match.groupValues[5])
            }
            groups[6] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(match.groupValues[6])
            }
            groups[7] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(match.groupValues[7])
            }
            groups[8] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(match.groupValues[8])
            }
            groups[9] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                append(match.groupValues[9])
            }
            groups[10] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                append(match.groupValues[10])
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(cleanStray(text.substring(cursor)).trimEnd())
    }
}

/**
 * Renders assistant replies as clean chat text: Markdown bold/italic/code markers
 * are converted to styled spans (never shown raw) and bullets become "•".
 */
fun assistantAnnotatedText(markdown: String): AnnotatedString {
    val lines = parseAssistantLines(markdown)
    return buildAnnotatedString {
        var wroteAny = false
        var pendingBlank = 0
        for (line in lines) {
            if (line.blank) {
                pendingBlank++
                continue
            }
            if (wroteAny) {
                repeat(if (pendingBlank > 0) 2 else 1) { append('\n') }
            }
            pendingBlank = 0
            wroteAny = true
            if (line.heading) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInline(line.inline)
                }
            } else {
                if (line.prefix.isNotEmpty()) append(line.prefix)
                appendInline(line.inline)
            }
        }
    }
}

fun cleanAssistantMarkdown(markdown: String): String = assistantAnnotatedText(markdown).text
