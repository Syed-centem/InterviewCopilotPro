package com.interviewcopilot.core.ai

import com.interviewcopilot.core.model.QuestionCategory

/**
 * Incrementally parses Gemini 2.5 Flash streaming output into:
 * - QuestionCategory ([CATEGORY: ...])
 * - Small-talk suppression ([SUPPRESS])
 * - Pinned 3-bullet Anchor Summary ([ANCHORS])
 * - Adaptive formatted teleprompter script ([SCRIPT])
 */
class AdaptiveStreamParser {

    data class ParsedSnapshot(
        val category: QuestionCategory = QuestionCategory.GENERAL,
        val isSuppressed: Boolean = false,
        val anchors: List<String> = emptyList(),
        val body: String = ""
    )

    private val buffer = StringBuilder()

    fun appendChunk(chunk: String): ParsedSnapshot {
        buffer.append(chunk)
        return parse(buffer.toString())
    }

    fun snapshot(): ParsedSnapshot = parse(buffer.toString())

    private fun parse(raw: String): ParsedSnapshot {
        val trimmed = raw.trimStart()
        if (trimmed.contains("[SUPPRESS]", ignoreCase = true)) {
            return ParsedSnapshot(
                category = QuestionCategory.SMALL_TALK,
                isSuppressed = true,
                anchors = emptyList(),
                body = ""
            )
        }

        val category = extractCategory(trimmed)
        val anchorsIndex = trimmed.indexOf("[ANCHORS]", ignoreCase = true)
        val scriptIndex = trimmed.indexOf("[SCRIPT]", ignoreCase = true)

        val anchors: List<String> = if (anchorsIndex >= 0) {
            val endIdx = if (scriptIndex > anchorsIndex) scriptIndex else trimmed.length
            val section = trimmed.substring(anchorsIndex + "[ANCHORS]".length, endIdx)
            section.lines()
                .map {
                    it.trim()
                        .removePrefix("-")
                        .removePrefix("*")
                        .removePrefix("•")
                        .replace("**", "")
                        .replace("`", "")
                        .trim()
                }
                .filter { it.isNotEmpty() && !it.startsWith("[") }
                .take(3)
        } else {
            emptyList()
        }

        val body: String = when {
            scriptIndex >= 0 -> trimmed.substring(scriptIndex + "[SCRIPT]".length).trimStart()
            anchorsIndex >= 0 -> ""
            else -> {
                // Before [ANCHORS] or if model omitted headers, strip any [CATEGORY: ...] line
                trimmed.lines()
                    .filterNot { it.trim().startsWith("[CATEGORY:", ignoreCase = true) }
                    .joinToString("\n")
                    .trimStart()
            }
        }

        return ParsedSnapshot(
            category = category,
            isSuppressed = category == QuestionCategory.SMALL_TALK,
            anchors = anchors,
            body = body
        )
    }

    private fun extractCategory(text: String): QuestionCategory {
        val match = CATEGORY_REGEX.find(text) ?: return QuestionCategory.GENERAL
        val token = match.groupValues.getOrNull(1)?.uppercase()?.trim().orEmpty()
        return when {
            token.contains("BEHAVIOR") -> QuestionCategory.BEHAVIORAL
            token.contains("TECH") -> QuestionCategory.TECHNICAL
            token.contains("COD") -> QuestionCategory.CODING
            token.contains("SMALL") -> QuestionCategory.SMALL_TALK
            else -> QuestionCategory.GENERAL
        }
    }

    private companion object {
        val CATEGORY_REGEX = Regex("""\[CATEGORY:\s*([A-Z_]+)]""", RegexOption.IGNORE_CASE)
    }
}
