package com.interviewcopilot.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FillerWordAnalyzerTest {

    @Test
    fun `counts and ranks candidate filler words accurately`() {
        val utterances = listOf(
            "So basically I led the migration, like, across three teams.",
            "Um, actually we cut latency by 40 percent, basically overnight."
        )
        val stats = FillerWordAnalyzer.analyze(utterances)
        assertTrue(stats.isNotEmpty())
        assertEquals("basically", stats.first().word)
        assertEquals(2, stats.first().count)
        assertEquals(1, stats.first { it.word == "um" }.count)
        assertEquals(1, stats.first { it.word == "like" }.count)
    }

    @Test
    fun `returns empty list for clean crisp speech`() {
        val stats = FillerWordAnalyzer.analyze(listOf("We reduced p95 latency from 1.8s to 430ms."))
        assertTrue(stats.isEmpty())
    }
}
