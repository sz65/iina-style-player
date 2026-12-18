package com.iinastyle.player.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedsTest {
    @Test
    fun `normal playback speed cycles with one as default`() {
        assertEquals(2f, PlaybackSpeeds.nextPlayback(1f))
        assertEquals(3f, PlaybackSpeeds.nextPlayback(2f))
        assertEquals(5f, PlaybackSpeeds.nextPlayback(3f))
        assertEquals(1f, PlaybackSpeeds.nextPlayback(5f))
    }

    @Test
    fun `long press boosts above current speed`() {
        assertEquals(2f, PlaybackSpeeds.boostFor(1f))
        assertEquals(3f, PlaybackSpeeds.boostFor(2f))
        assertEquals(5f, PlaybackSpeeds.boostFor(3f))
        assertEquals(5f, PlaybackSpeeds.boostFor(5f))
    }
}
