package com.iinastyle.player.asr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CloudAsrClientTest {

    @Test
    fun `endpoint supports deepseek and openai compatible conventions`() {
        assertEquals(
            "https://api.deepseek.com/v1/tools/asr",
            CloudAsrClient.endpoint("https://api.deepseek.com/v1/tools/asr"),
        )
        assertEquals(
            "https://api.siliconflow.cn/v1/audio/transcriptions",
            CloudAsrClient.endpoint("https://api.siliconflow.cn/"),
        )
        assertEquals(
            "https://api.groq.com/openai/v1/audio/transcriptions",
            CloudAsrClient.endpoint("https://api.groq.com/openai/v1"),
        )
        assertEquals(
            "https://api.openai.com/v1/audio/transcriptions",
            CloudAsrClient.endpoint("https://api.openai.com/v1/audio/transcriptions"),
        )
    }

    @Test
    fun `wav header contains correct sizes and format`() {
        val pcm = ByteArray(3200)
        val wav = WavEncoder.wrapPcm16(pcm)
        assertEquals(3244, wav.size)
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(ByteArray(4).also { header.get(it) }))
        assertEquals(36 + pcm.size, header.int)
        assertEquals("WAVE", String(ByteArray(4).also { header.get(it) }))
        assertEquals("fmt ", String(ByteArray(4).also { header.get(it) }))
        assertEquals(16, header.int)
        assertEquals(1.toShort(), header.short)
        assertEquals(1.toShort(), header.short)
        assertEquals(16000, header.int)
        assertEquals(32000, header.int)
        assertEquals(2.toShort(), header.short)
        assertEquals(16.toShort(), header.short)
        assertEquals("data", String(ByteArray(4).also { header.get(it) }))
        assertEquals(pcm.size, header.int)
    }

    @Test
    fun `silence detection separates quiet and loud audio`() {
        assertEquals(0.0, WavEncoder.averageAmplitude(ByteArray(100)), 0.0)
        val loud = ByteArray(100)
        for (i in loud.indices step 2) {
            loud[i] = 0x00
            loud[i + 1] = 0x20 // 8192
        }
        assertTrue(WavEncoder.averageAmplitude(loud) > 8000)
    }
}
