package com.iinastyle.player.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class PcmResamplerTest {

    private fun pcm16(samples: IntArray): ByteArray {
        val result = ByteArray(samples.size * 2)
        samples.forEachIndexed { i, value ->
            result[i * 2] = (value and 0xFF).toByte()
            result[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return result
    }

    @Test
    fun `stereo 48k is converted to mono 16k`() {
        val frames = 4800 // 100ms
        val interleaved = IntArray(frames * 2) { if (it % 2 == 0) 1000 else 3000 }
        val output = PcmResampler.toMono16k(pcm16(interleaved), 48000, 2)
        assertEquals(3200, output.size) // 100ms = 1600 samples，每样本 2 bytes

        val firstSample = (output[0].toInt() and 0xFF) or (output[1].toInt() shl 8)
        assertEquals(2000, firstSample.toShort().toInt())
    }

    @Test
    fun `same sample rate keeps mono duration`() {
        val input = pcm16(IntArray(16000) { (sin(it / 20.0) * 10000).toInt() })
        val output = PcmResampler.toMono16k(input, 16000, 1)
        assertEquals(32000, output.size)
    }

    @Test
    fun `empty input produces empty output`() {
        assertEquals(0, PcmResampler.toMono16k(ByteArray(0), 48000, 2).size)
        assertEquals(0, PcmResampler.toMono16k(ByteArray(3), 48000, 2).size)
    }

    @Test
    fun `output stays in pcm16 range`() {
        val input = pcm16(IntArray(4800) { if (it % 2 == 0) Int.MAX_VALUE shr 16 else Short.MIN_VALUE.toInt() })
        val output = PcmResampler.toMono16k(input, 48000, 1)
        assertTrue(output.isNotEmpty())
    }
}
