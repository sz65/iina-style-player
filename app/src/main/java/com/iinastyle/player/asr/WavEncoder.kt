package com.iinastyle.player.asr

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 云端转写接口要求上传音频文件，这里为裸 PCM16 补一个标准 44 字节 WAV 头。 */
object WavEncoder {

    fun wrapPcm16(pcm: ByteArray, sampleRate: Int = PcmResampler.TARGET_SAMPLE_RATE): ByteArray {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16) // PCM fmt chunk size
        header.putShort(1) // PCM format
        header.putShort(1) // mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2) // byte rate
        header.putShort(2) // block align
        header.putShort(16) // bits per sample
        header.put("data".toByteArray())
        header.putInt(pcm.size)
        return header.array() + pcm
    }

    fun averageAmplitude(pcm: ByteArray): Double {
        if (pcm.size < 2) return 0.0
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            sum += kotlin.math.abs(sample.toInt())
            count++
            i += 2
        }
        return if (count == 0) 0.0 else sum / count
    }
}
