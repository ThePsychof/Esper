package com.thepsychof.esper.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleTimingTest {
    @Test
    fun parsesSrtCuesAndAppliesDelayAgainstPlaybackPosition() {
        val source = "1\r\n00:00:01,000 --> 00:00:02,500\r\n<i>Hello</i>\r\n"
        val cues = SubtitleTiming.parse(source)

        assertEquals(1, cues.size)
        assertEquals(null, SubtitleTiming.textAt(cues, 1_000, 250))
        assertEquals("Hello", SubtitleTiming.textAt(cues, 1_250, 250))
        assertEquals("Hello", SubtitleTiming.textAt(cues, 750, -250))
        assertEquals(null, SubtitleTiming.textAt(cues, 2_250, -250))
    }

    @Test
    fun parsesWebVttCueSettingsAndKeepsMultilineCaptions() {
        val source = "WEBVTT\n\nintro\n00:00.500 --> 00:02.000\talign:start\nHello\nworld\n"
        val cues = SubtitleTiming.parse(source)

        assertEquals("Hello\nworld", SubtitleTiming.textAt(cues, 1_000, 0))
        assertEquals(null, SubtitleTiming.textAt(cues, 2_000, 0))
    }

    @Test
    fun rejectsMalformedMillisecondsAndMinuteValues() {
        val source = """
            00:00:01,00 --> 00:00:02,000
            Invalid milliseconds

            00:xx:01,000 --> 00:00:02,000
            Invalid minute
        """.trimIndent()

        assertEquals(emptyList<TimedSubtitleCue>(), SubtitleTiming.parse(source))
    }
}
