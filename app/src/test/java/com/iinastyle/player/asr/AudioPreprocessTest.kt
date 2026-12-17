package com.iinastyle.player.asr

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioPreprocessTest {

    @Test
    fun `float pcm is converted to 16 bit`() {
        val input = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(1.0f).putFloat(0.0f).putFloat(-1.0f).array()
        val output = AudioPcmExtractor.floatToPcm16(input)
        assertEquals(6, output.size)
        fun sample(index: Int): Int {
            val i = index * 2
            return ((output[i + 1].toInt() shl 8) or (output[i].toInt() and 0xFF)).toShort().toInt()
        }
        assertEquals(Short.MAX_VALUE.toInt(), sample(0))
        assertEquals(0, sample(1))
        assertEquals(-Short.MAX_VALUE.toInt(), sample(2))
    }

    @Test
    fun `preprocess progress is clamped`() {
        assertEquals(0.5f, PreprocessState(audioPositionMs = 5000, durationMs = 10000).progress, 0.0001f)
        assertEquals(1.0f, PreprocessState(audioPositionMs = 15000, durationMs = 10000).progress, 0.0001f)
        assertEquals(0.0f, PreprocessState(audioPositionMs = 1000, durationMs = 0).progress, 0.0001f)
    }
}
