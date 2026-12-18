package com.iinastyle.player.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedsTest {
    @Test
    fun `long press speed cycles through two three five`() {
        assertEquals(3f, PlaybackSpeeds.nextLongPress(2f))
        assertEquals(5f, PlaybackSpeeds.nextLongPress(3f))
        assertEquals(2f, PlaybackSpeeds.nextLongPress(5f))
        assertEquals(2f, PlaybackSpeeds.nextLongPress(1f))
    }
}
