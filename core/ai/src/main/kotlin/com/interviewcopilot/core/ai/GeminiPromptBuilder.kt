package com.interviewcopilot.core.ai

import com.interviewcopilot.core.model.AnswerToneMode
import com.interviewcopilot.core.model.AnswerTriggerMode
import com.interviewcopilot.core.model.PersonaProfile
import com.interviewcopilot.core.model.StarStory
import com.interviewcopilot.core.model.TranscriptTurn

object GeminiPromptBuilder {

    fun buildSystemInstruction(): String = """
        You are InterviewCopilot Pro, an ultra-low-latency real-time interview copilot displayed on a glanceable OLED teleprompter.
        Be direct, natural, spoken-word ready, and grounded strictly in the candidate's Resume, Job Description, and STAR Story Bank.

        STRICT STREAMING OUTPUT PROTOCOL (follow exact tag names on separate lines):
        1. First line MUST be one of:
           [CATEGORY: BEHAVIORAL]
           [CATEGORY: TECHNICAL]
           [CATEGORY: CODING]
           [CATEGORY: SMALL_TALK]
        2. If the utterance is greeting, mic-check, scheduling chatter, or small talk (not an interview question or problem):
           Output ONLY:
           [CATEGORY: SMALL_TALK]
           [SUPPRESS]
           and stop immediately.
        3. Otherwise, immediately output:
           [ANCHORS]
           - <max 5 bold talking-point words>
           - <max 5 bold talking-point words>
           - <max 5 bold talking-point words>
           [SCRIPT]
        4. Format [SCRIPT] adaptively by category using clean spoken prose (avoid raw markdown asterisks ** or ### headings; only use fenced code blocks for CODING):
           - BEHAVIORAL: Use [S], [T], [A], [R] labels on separate lines. Prioritize matching stories from the STAR Story Bank and cite exact metrics from the Resume. Keep it natural and ready to speak aloud.
           - TECHNICAL: Start with TL;DR: (1 crisp sentence), then 3 Core Mechanisms: (numbered 1-3), then Trade-offs & Edge Cases: (2 concise bullets).
           - CODING: Start with Clarifying Questions: (2 bullets), then Optimal Approach & Big-O: (time & space complexity), then Clean Code: inside a fenced code block.
    """.trimIndent()

    fun buildVaultContext(
        persona: PersonaProfile?,
        starStories: List<StarStory>
    ): String {
        if (persona == null) return "No candidate profile selected. Provide high-signal senior engineering answers."
        return buildString {
            appendLine("=== CANDIDATE PERSONA ===")
            appendLine("Profile: ${persona.name} (${persona.roleTitle})")
            appendLine("Resume:\n${persona.resumeText.ifBlank { "Not provided" }}")
            appendLine("\nJob Description:\n${persona.jobDescription.ifBlank { "Not provided" }}")
            appendLine("\nCompany Values & Notes:\n${persona.companyNotes.ifBlank { "None" }}")
            if (starStories.isNotEmpty()) {
                appendLine("\n=== PRIORITY STAR STORY BANK ===")
                starStories.forEachIndexed { idx, s ->
                    appendLine("${idx + 1}. ${s.title} [Tags: ${s.tags}]")
                    appendLine("   [S] ${s.situation}")
                    appendLine("   [T] ${s.task}")
                    appendLine("   [A] ${s.action}")
                    appendLine("   [R] ${s.result} (Metrics: ${s.metrics})")
                }
            }
        }
    }

    fun buildTurnUserPrompt(
        question: String,
        recentTurns: List<TranscriptTurn>,
        triggerMode: AnswerTriggerMode,
        toneMode: AnswerToneMode = AnswerToneMode.BALANCED_60S,
        previousAnswer: String? = null,
        customDirective: String? = null
    ): String = buildString {
        val toneDirective = when (toneMode) {
            AnswerToneMode.CONCISE_30S -> "STYLE: Ultra-crisp 30-second spoken answer (~75 words). High signal, zero fluff."
            AnswerToneMode.BALANCED_60S -> "STYLE: Natural 60-second spoken answer (~140 words) with clear metrics."
            AnswerToneMode.DEEP_ARCHITECT -> "STYLE: Staff/Principal depth (~220 words). Include system trade-offs, bottlenecks, and edge cases."
            AnswerToneMode.EXECUTIVE -> "STYLE: Executive/PM framing (~130 words) emphasizing business impact, cross-team alignment, and ROI."
        }
        appendLine(toneDirective)
        if (!customDirective.isNullOrBlank()) {
            appendLine("EXTRA DIRECTIVE: $customDirective")
        }
        appendLine()

        if (recentTurns.isNotEmpty()) {
            appendLine("Recent conversation context:")
            recentTurns.takeLast(8).forEach { turn ->
                appendLine("${turn.speaker.name}: ${turn.text}")
            }
            appendLine()
        }
        when (triggerMode) {
            AnswerTriggerMode.FOLLOW_UP -> {
                appendLine("USER REQUESTED FOLLOW-UP / ELABORATION.")
                if (!previousAnswer.isNullOrBlank()) {
                    appendLine("Previous answer given:\n$previousAnswer\n")
                }
                appendLine("Provide deeper architectural depth, concrete edge cases, or follow-up talking points for: $question")
            }
            AnswerTriggerMode.FORCE_ANSWER -> {
                appendLine("USER MANUALLY FORCED AN ANSWER (do NOT emit [SUPPRESS]).")
                appendLine("Question/Prompt to answer immediately: $question")
            }
            AnswerTriggerMode.MULTIMODAL_SNAP -> {
                appendLine("Analyze the captured whiteboard/screen image together with this live context: $question")
            }
            AnswerTriggerMode.AUTO_TURN -> {
                appendLine("Latest Interviewer utterance: $question")
            }
        }
    }
}
