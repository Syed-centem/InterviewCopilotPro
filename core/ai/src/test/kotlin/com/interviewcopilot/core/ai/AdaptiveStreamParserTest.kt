package com.interviewcopilot.core.ai

import com.interviewcopilot.core.model.QuestionCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveStreamParserTest {

    @Test
    fun `parses category anchors and script while stripping markdown stars from anchors`() {
        val parser = AdaptiveStreamParser()
        parser.appendChunk("[CATEGORY: TECHNICAL]\n[ANCHORS]\n")
        parser.appendChunk("- **Resilient Restart Loop**\n- `Context Caching`\n- Latest-Wins Cancel\n")
        parser.appendChunk("[SCRIPT]\nTL;DR: Pair watchdog restart with context caching.")

        val snap = parser.snapshot()
        assertEquals(QuestionCategory.TECHNICAL, snap.category)
        assertFalse(snap.isSuppressed)
        assertEquals(
            listOf("Resilient Restart Loop", "Context Caching", "Latest-Wins Cancel"),
            snap.anchors
        )
        assertTrue(snap.body.startsWith("TL;DR:"))
    }

    @Test
    fun `suppresses small talk immediately`() {
        val parser = AdaptiveStreamParser()
        val snap = parser.appendChunk("[CATEGORY: SMALL_TALK]\n[SUPPRESS]\n")
        assertEquals(QuestionCategory.SMALL_TALK, snap.category)
        assertTrue(snap.isSuppressed)
        assertTrue(snap.body.isEmpty())
    }
}
