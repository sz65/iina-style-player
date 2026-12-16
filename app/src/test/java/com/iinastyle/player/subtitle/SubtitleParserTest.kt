package com.iinastyle.player.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun `parse srt with chinese text`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            Hello, world!

            2
            00:01:02,250 --> 00:01:05,000
            第二行字幕
            包含两行
        """.trimIndent()
        val cues = SubtitleParser.parse(srt.toByteArray(), "a.srt")
        assertEquals(2, cues.size)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(3500L, cues[0].endMs)
        assertEquals(62250L, cues[1].startMs)
        assertEquals("第二行字幕\n包含两行", cues[1].text)
    }

    @Test
    fun `parse vtt without hour field`() {
        val vtt = """
            WEBVTT

            00:01.000 --> 00:04.000
            First cue

            01:02.500 --> 01:05.000
            Second cue
        """.trimIndent()
        val cues = SubtitleParser.parse(vtt.toByteArray(), "a.vtt")
        assertEquals(2, cues.size)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(62500L, cues[1].startMs)
    }

    @Test
    fun `vtt position settings are ignored`() {
        val vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000 line:90% position:50%\nText"
        val cues = SubtitleParser.parse(vtt.toByteArray(), "a.vtt")
        assertEquals(1, cues.size)
        assertEquals(2000L, cues[0].endMs)
    }

    @Test
    fun `html and ass tags are stripped`() {
        val srt = "1\n00:00:01,000 --> 00:00:02,000\n<i>Hello</i> {\\an8}world"
        val cues = SubtitleParser.parse(srt.toByteArray(), "a.srt")
        assertEquals("Hello world", cues[0].text)
    }

    @Test
    fun `gbk bytes fall back correctly`() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\n中文字幕"
        val bytes = text.toByteArray(charset("GBK"))
        val cues = SubtitleParser.parse(bytes, "a.srt")
        assertEquals("中文字幕", cues[0].text)
    }

    @Test
    fun `invalid timestamp returns null`() {
        assertNull(SubtitleParser.parseTimeRange("no time here"))
    }

    @Test
    fun `minute second form is not mistaken for hour minute`() {
        assertEquals(62500L, SubtitleParser.parseTimestamp("01:02.500"))
        assertEquals(3725000L, SubtitleParser.parseTimestamp("01:02:05.000"))
        assertEquals(61000L, SubtitleParser.parseTimestamp("01:01.000"))
    }

    @Test
    fun `vtt bare minute second is accepted`() {
        assertEquals(60000L, SubtitleParser.parseTimestamp("01:00"))
        assertEquals(5000L, SubtitleParser.parseTimestamp("00:05"))
    }

    @Test
    fun `format time switches to hour layout`() {
        assertEquals("00:05", SubtitleParser.formatTime(5000))
        assertEquals("1:00:01", SubtitleParser.formatTime(3601000))
    }

    @Test
    fun `cue contains uses half open interval`() {
        val cue = SubtitleCue(1, 1000, 2000, "x")
        assertTrue(cue.contains(1000))
        assertTrue(cue.contains(1999))
        assertTrue(!cue.contains(2000))
    }
}
