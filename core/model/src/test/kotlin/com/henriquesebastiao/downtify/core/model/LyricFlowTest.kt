package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricFlowTest {
    @Test fun enhancedLrcKeepsCueBoundariesAcrossRepeatsAndShifts() {
        val raw = "[00:01][00:12] <00:01.150>First part <00:02>next<00:02.72>\n[offset:100]"
        val lines = LyricsTiming.shift(LrcParser.parse(raw), 250)
        assertEquals(listOf(1150L, 12150L), lines.map { it.timeMs })
        lines.forEach {
            assertEquals("First part next", it.text)
            assertEquals(
                listOf(LyricChunk(0, 10, 150, 1000), LyricChunk(11, 15, 1000, 1720)),
                LyricFlow.chunks(it, 0),
            )
        }
        assertEquals("First part", Lyrics(lines, "<00:03.4>First <00:04>part").text)
    }

    @Test fun ordinaryLrcUsesWordWeightsAndDoesNotFillLongRests() {
        val line = LyricLine(4000, "A   longer, word")
        val chunks = LyricFlow.chunks(line, 5500)
        assertEquals(3, chunks.size)
        assertEquals(0L, chunks.first().fromMs)
        assertEquals(1500L, chunks.last().untilMs)
        assertTrue(chunks[1].untilMs - chunks[1].fromMs > chunks[0].untilMs)
        assertTrue(LyricFlow.chunks(line, 50000).last().untilMs < 5000)
        assertTrue(LyricFlow.chunks(line.copy(text = ""), 0).isEmpty())
        assertEquals(3, LyricFlow.chunks(line.copy(text = "一二三"), 0).size)
    }

    @Test fun adjacentSyllablesAndBadTimesKeepReadableText() {
        val lines = LrcParser.parse("[00:01]ab<00:01.5>cd<00:02>\n[00:03]<00:05>a <00:04>b")
        assertEquals(listOf(LyricChunk(0, 2, 0, 500), LyricChunk(2, 4, 500, 1000)), LyricFlow.chunks(lines[0], 3000))
        assertEquals("a b", lines[1].text)
        assertEquals(2, LyricFlow.chunks(lines[1], 0).size)
    }
}
