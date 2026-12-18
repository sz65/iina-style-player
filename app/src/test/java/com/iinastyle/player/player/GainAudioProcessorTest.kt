package com.iinastyle.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GainAudioProcessorTest {
    @Test
    fun `unity gain is bit exact`() {
        assertEquals(12000, GainAudioProcessor.applyGain(12000, 1f))
        assertEquals(-12000, GainAudioProcessor.applyGain(-12000, 1f))
    }

    @Test
    fun `gain increases quiet samples`() {
        val boosted = GainAudioProcessor.applyGain(1000, 2f)
        assertTrue(boosted > 1000)
        assertTrue(GainAudioProcessor.applyGain(-1000, 2f) < -1000)
    }

    @Test
    fun `soft limiter prevents clipping and preserves sign`() {
        val positive = GainAudioProcessor.applyGain(Short.MAX_VALUE.toInt(), 3f)
        val negative = GainAudioProcessor.applyGain(Short.MIN_VALUE.toInt(), 3f)
        assertTrue(positive in 1..Short.MAX_VALUE.toInt())
        assertTrue(negative in Short.MIN_VALUE.toInt()..0)
        assertTrue(negative < 0)
    }
}
