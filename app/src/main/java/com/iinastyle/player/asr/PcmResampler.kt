package com.iinastyle.player.asr

import kotlin.math.roundToInt

/** 把播放器输出的多声道 PCM16 转为 faster-whisper 需要的 16kHz 单声道。 */
object PcmResampler {

    const val TARGET_SAMPLE_RATE = 16000

    fun toMono16k(input: ByteArray, sampleRate: Int, channelCount: Int): ByteArray {
        require(sampleRate > 0) { "sampleRate must be positive" }
        require(channelCount > 0) { "channelCount must be positive" }
        if (input.isEmpty()) return ByteArray(0)

        val bytesPerFrame = channelCount * 2
        val frameCount = input.size / bytesPerFrame
        if (frameCount == 0) return ByteArray(0)

        val mono = FloatArray(frameCount)
        for (frame in 0 until frameCount) {
            var sum = 0
            for (channel in 0 until channelCount) {
                val offset = frame * bytesPerFrame + channel * 2
                val low = input[offset].toInt() and 0xFF
                val high = input[offset + 1].toInt()
                sum += ((high shl 8) or low).toShort().toInt()
            }
            mono[frame] = sum.toFloat() / channelCount
        }

        val outputFrames = (frameCount.toDouble() * TARGET_SAMPLE_RATE / sampleRate).toInt()
        if (outputFrames <= 0) return ByteArray(0)
        val output = ByteArray(outputFrames * 2)
        val step = sampleRate.toDouble() / TARGET_SAMPLE_RATE
        for (i in 0 until outputFrames) {
            // 线性插值比重采样为最近邻更平滑，且不需要引入额外 DSP 依赖。
            val position = i * step
            val left = position.toInt().coerceIn(0, frameCount - 1)
            val right = (left + 1).coerceAtMost(frameCount - 1)
            val fraction = (position - left).toFloat()
            val sample = mono[left] + (mono[right] - mono[left]) * fraction
            val value = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output[i * 2] = (value and 0xFF).toByte()
            output[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return output
    }
}
