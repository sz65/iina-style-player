package com.iinastyle.player.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VisibleCueSelectorTest {

    private val cue = SubtitleCue(1_000_000, 24_000, 27_000, "Hello")

    @Test
    fun `normal subtitles disappear after end time`() {
        val state = SubtitleState(cues = listOf(cue), fileName = "movie.srt")
        assertEquals(cue, selectVisibleCue(state, 25_000, false))
        assertNull(selectVisibleCue(state, 37_000, false))
    }

    @Test
    fun `live transcription keeps latest cue after its block ends`() {
        val state = SubtitleState(cues = listOf(cue), fileName = "实时语音识别")
        assertEquals(cue, selectVisibleCue(state, 37_000, false))
    }

    @Test
    fun `running transcription keeps latest cue regardless of filename`() {
        val state = SubtitleState(cues = listOf(cue))
        assertEquals(cue, selectVisibleCue(state, 37_000, true))
    }

    @Test
    fun `seeking before first cue shows nothing`() {
        val state = SubtitleState(cues = listOf(cue), fileName = "实时语音识别")
        assertNull(selectVisibleCue(state, 10_000, true))
    }
}
