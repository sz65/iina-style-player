package com.iinastyle.player.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePackageTest {

    @Test
    fun `video key is stable and content sensitive`() {
        val key = VideoKeyHasher.digest(1000, "first".toByteArray(), "last".toByteArray())
        assertEquals(key, VideoKeyHasher.digest(1000, "first".toByteArray(), "last".toByteArray()))
        assertFalse(key == VideoKeyHasher.digest(1001, "first".toByteArray(), "last".toByteArray()))
        assertEquals(64, key.length)
    }

    @Test
    fun `processed ranges merge continuously`() {
        val ranges = listOf(TimeRange(0, 1000), TimeRange(2000, 3000))
        val merged = ranges.merge(TimeRange(1000, 2000))
        assertEquals(listOf(TimeRange(0, 3000)), merged)
    }

    @Test
    fun `overlapping ranges do not inflate coverage`() {
        val ranges = listOf(TimeRange(0, 2000), TimeRange(500, 2500))
        assertTrue(ranges.isMostlyProcessed(0, 2500))
        assertFalse(ranges.isMostlyProcessed(0, 5000))
    }

    @Test
    fun `mostly processed threshold avoids repeat requests`() {
        val ranges = listOf(TimeRange(0, 3000))
        assertTrue(ranges.isMostlyProcessed(0, 3000))
        assertTrue(ranges.isMostlyProcessed(0, 3500))
        assertFalse(ranges.isMostlyProcessed(0, 5000))
        assertFalse(emptyList<TimeRange>().isMostlyProcessed(0, 1000))
    }

    @Test
    fun `offline package restores cues and translations`() {
        val saved = SubtitlePackage(
            videoKey = "abc",
            targetLanguage = "简体中文",
            translationModel = "deepseek-chat",
            cues = listOf(StoredSubtitleCue(1_000_000, 1000, 2500, "Hello", "你好")),
        )
        val state = saved.toSubtitleState()
        assertEquals("Hello", state.cues.single().text)
        assertEquals("你好", state.translations[1_000_000])
        assertEquals("离线字幕包", state.fileName)
    }

    @Test
    fun `srt export uses sequential indexes and bilingual lines`() {
        val state = SubtitleState(
            cues = listOf(SubtitleCue(1_000_000, 1000, 2500, "Hello")),
            translations = mapOf(1_000_000 to "你好"),
        )
        val expected = "1\n00:00:01,000 --> 00:00:02,500\nHello\n你好"
        assertTrue(state.toSrt().startsWith(expected))
        assertFalse(state.toSrt(bilingual = false).contains("你好"))
    }
}
