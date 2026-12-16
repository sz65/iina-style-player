package com.iinastyle.player.asr

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

/**
 * 从 Media3 音频处理器链分流 PCM，不改变原音频输出。
 * streamPositionMs 是已采集音频的时长，用于把服务端识别结果映射回播放时间轴。
 */
@UnstableApi
class AsrAudioCapturer(
    private val onPcm: (ByteArray) -> Unit,
) {
    @Volatile
    var enabled: Boolean = false

    private val capturedMs = AtomicLong(0L)

    @Volatile
    private var inputSampleRate: Int = 48000

    @Volatile
    private var inputChannels: Int = 2

    val sink: TeeAudioProcessor.AudioBufferSink = object : TeeAudioProcessor.AudioBufferSink {
        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            inputSampleRate = sampleRateHz
            inputChannels = channelCount
            capturedMs.set(0)
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            if (!enabled || inputSampleRate <= 0) {
                buffer.position(buffer.limit())
                return
            }
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val output = PcmResampler.toMono16k(bytes, inputSampleRate, inputChannels)
            if (output.isNotEmpty()) {
                capturedMs.addAndGet(output.size * 1000L / (PcmResampler.TARGET_SAMPLE_RATE * 2))
                onPcm(output)
            }
        }
    }

    val processor: TeeAudioProcessor = TeeAudioProcessor(sink)

    fun streamPositionMs(): Long = capturedMs.get()

    fun reset() {
        capturedMs.set(0)
    }
}
