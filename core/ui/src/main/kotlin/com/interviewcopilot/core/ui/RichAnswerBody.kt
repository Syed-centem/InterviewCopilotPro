package com.interviewcopilot.core.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Renders AI answers cleanly with zero raw Markdown symbols (**bold**, *italic*, ###, `code`)
 * leaking to the screen, even while tokens are still mid-stream.
 */
@Composable
fun RichAnswerBody(
    text: String,
    fontSizeSp: Float = 18f,
    fontFamily: FontFamily = FontFamily.SansSerif,
    showCodeCopyButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val segments = remember(text) { splitAnswerSegments(text) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        segments.forEach { segment ->
            if (segment.isCode) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0A101D),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = segment.language.ifBlank { "CODE" }.uppercase(),
                                color = Color(0xFFF59E0B),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                            if (showCodeCopyButton) {
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(segment.content)) },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy code",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = segment.content,
                            color = Color(0xFFE2E8F0),
                            fontSize = (fontSizeSp * 0.78f).coerceAtLeast(12f).sp,
                            lineHeight = (fontSizeSp * 1.22f).sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            } else {
                val annotated = remember(segment.content) { formatSpokenAnnotatedString(segment.content) }
                Text(
                    text = annotated,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.50f).sp,
                    letterSpacing = 0.15.sp,
                    fontFamily = fontFamily
                )
            }
        }
    }
}

fun estimateSpokenSeconds(text: String): Int {
    val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
    if (words == 0) return 0
    return ((words / 140.0) * 60.0).toInt().coerceAtLeast(5)
}

private data class AnswerSegment(
    val isCode: Boolean,
    val content: String,
    val language: String = ""
)

private fun splitAnswerSegments(raw: String): List<AnswerSegment> {
    val out = mutableListOf<AnswerSegment>()
    val regex = Regex("```([a-zA-Z0-9_+-]*)\\n?([\\s\\S]*?)```")
    var lastEnd = 0
    for (match in regex.findAll(raw)) {
        if (match.range.first > lastEnd) {
            val prose = raw.substring(lastEnd, match.range.first).trim()
            if (prose.isNotEmpty()) out.add(AnswerSegment(isCode = false, content = prose))
        }
        out.add(
            AnswerSegment(
                isCode = true,
                content = match.groupValues[2].trim(),
                language = match.groupValues[1].trim()
            )
        )
        lastEnd = match.range.last + 1
    }
    if (lastEnd < raw.length) {
        val tail = raw.substring(lastEnd)
        // Handle an unclosed fenced code block smoothly while streaming
        val openFenceIdx = tail.indexOf("```")
        if (openFenceIdx >= 0) {
            val proseBefore = tail.substring(0, openFenceIdx).trim()
            if (proseBefore.isNotEmpty()) out.add(AnswerSegment(isCode = false, content = proseBefore))
            val afterFence = tail.substring(openFenceIdx + 3)
            val firstNewline = afterFence.indexOf('\n')
            val lang = if (firstNewline > 0) afterFence.substring(0, firstNewline).trim() else ""
            val codeBody = if (firstNewline >= 0) afterFence.substring(firstNewline + 1) else afterFence
            out.add(AnswerSegment(isCode = true, content = codeBody.trimStart(), language = lang))
        } else {
            val cleanTail = tail.trim()
            if (cleanTail.isNotEmpty()) out.add(AnswerSegment(isCode = false, content = cleanTail))
        }
    }
    return if (out.isEmpty()) listOf(AnswerSegment(isCode = false, content = raw)) else out
}

internal fun formatSpokenAnnotatedString(text: String): AnnotatedString = buildAnnotatedString {
    val lines = text.lines()
    lines.forEachIndexed { idx, rawLine ->
        val trimmed = rawLine.trimStart()
        when {
            // Markdown Headings (#, ##, ###)
            trimmed.startsWith("#") -> {
                val heading = trimmed.trimStart('#').trim()
                withStyle(SpanStyle(color = Color(0xFF38BDF8), fontWeight = FontWeight.ExtraBold)) {
                    appendCleanInline(heading)
                }
            }
            // STAR tags [S], [T], [A], [R]
            listOf("[S]", "[T]", "[A]", "[R]").any { trimmed.startsWith(it) } -> {
                val tag = listOf("[S]", "[T]", "[A]", "[R]").first { trimmed.startsWith(it) }
                val tagColor = when (tag) {
                    "[S]" -> Color(0xFF38BDF8)
                    "[T]" -> Color(0xFFA78BFA)
                    "[A]" -> Color(0xFF34D399)
                    else -> Color(0xFFF59E0B)
                }
                withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.ExtraBold)) {
                    append("$tag ")
                }
                appendCleanInline(trimmed.removePrefix(tag).trimStart())
            }
            // Bullet lists (* item or - item)
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                withStyle(SpanStyle(color = Color(0xFF34D399), fontWeight = FontWeight.Bold)) {
                    append("• ")
                }
                appendCleanInline(trimmed.drop(2).trimStart())
            }
            else -> {
                appendCleanInline(rawLine)
            }
        }
        if (idx < lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.appendCleanInline(line: String) {
    // Tokenizes **bold**, `inlineCode`, *italic*, and numbers/metrics cleanly; strips stray markers mid-stream
    val tokenRegex = Regex("(\\*\\*[^*]+\\*\\*|`[^`]+`|\\*[^*\\n]+\\*)")
    var cursor = 0
    for (match in tokenRegex.findAll(line)) {
        if (match.range.first > cursor) {
            appendPlainWithMetricHighlight(line.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                withStyle(SpanStyle(color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)) {
                    append(token.substring(2, token.length - 2))
                }
            }
            token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                withStyle(
                    SpanStyle(
                        color = Color(0xFFFBBF24),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    )
                ) {
                    append(token.substring(1, token.length - 1))
                }
            }
            token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                withStyle(SpanStyle(color = Color(0xFFE2E8F0), fontStyle = FontStyle.Italic)) {
                    append(token.substring(1, token.length - 1))
                }
            }
            else -> appendPlainWithMetricHighlight(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < line.length) {
        // Strip any unclosed streaming ** or ` so partial tokens never show raw asterisks
        val tail = line.substring(cursor)
        val sanitized = tail.replace("**", "").replace("`", "")
        val hasOpenBold = tail.contains("**")
        if (hasOpenBold) {
            withStyle(SpanStyle(color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)) {
                append(sanitized)
            }
        } else {
            appendPlainWithMetricHighlight(sanitized)
        }
    }
}

private fun AnnotatedString.Builder.appendPlainWithMetricHighlight(segment: String) {
    val clean = segment.replace("**", "").replace("`", "")
    val metricRegex = Regex("(\\b\\d+(?:\\.\\d+)?(?:%|ms|s|x|k|M|B|\\+)?\\b|O\\([^)]+\\))")
    var cursor = 0
    for (m in metricRegex.findAll(clean)) {
        if (m.range.first > cursor) {
            withStyle(SpanStyle(color = Color(0xFFF8FAFC))) {
                append(clean.substring(cursor, m.range.first))
            }
        }
        withStyle(SpanStyle(color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold)) {
            append(m.value)
        }
        cursor = m.range.last + 1
    }
    if (cursor < clean.length) {
        withStyle(SpanStyle(color = Color(0xFFF8FAFC))) {
            append(clean.substring(cursor))
        }
    }
}
