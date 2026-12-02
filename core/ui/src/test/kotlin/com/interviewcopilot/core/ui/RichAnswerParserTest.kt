package com.interviewcopilot.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichAnswerParserTest {

    @Test
    fun `estimateSpokenSeconds scales reasonably with word count`() {
        val words140 = List(140) { "word" }.joinToString(" ")
        assertEquals(60, estimateSpokenSeconds(words140))
        assertEquals(0, estimateSpokenSeconds("   "))
    }

    @Test
    fun `formatSpokenAnnotatedString strips raw bold backticks and headings even mid-stream`() {
        val sample = """
            ### Core Architecture
            **TL;DR:** Use `EncryptedSharedPreferences` for **key storage
            - **Zero leakage** across views
            [S] Handled 430ms p95 latency
        """.trimIndent()

        val formattedText = formatSpokenAnnotatedString(sample).text
        assertFalse(formattedText.contains("**"))
        assertFalse(formattedText.contains("###"))
        assertFalse(formattedText.contains("`"))
        assertTrue(formattedText.contains("Core Architecture"))
        assertTrue(formattedText.contains("TL;DR:"))
        assertTrue(formattedText.contains("Zero leakage"))
        assertTrue(formattedText.contains("[S] "))
    }
}
