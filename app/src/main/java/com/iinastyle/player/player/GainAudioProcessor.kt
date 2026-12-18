package com.iinastyle.player.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/** 对 PCM16 做数字增益，并用 soft-knee 曲线限制峰值，避免直接 clipping 产生爆音。 */
@UnstableApi
class GainAudioProcessor : AudioProcessor {
    @Volatile
    var gain: Float = 1f

    private var format = AudioProcessor.AudioFormat.NOT_SET
    private var outputBuffer = AudioProcessor.EMPTY_BUFFER
    private var ended = false

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        format = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean =
        format.encoding == C.ENCODING_PCM_16BIT && gain != 1f

    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = ByteBuffer.allocateDirect(inputBuffer.remaining()).order(inputBuffer.order())
        val currentGain = gain
        while (inputBuffer.hasRemaining()) {
            output.putShort(applyGain(inputBuffer.short.toInt(), currentGain).toShort())
        }
        output.flip()
        outputBuffer = output
    }

    override fun queueEndOfStream() {
        ended = true
    }

    override fun getOutput(): ByteBuffer {
        val output = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return output
    }

    override fun isEnded(): Boolean = ended && outputBuffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        ended = false
    }

    override fun reset() {
        format = AudioProcessor.AudioFormat.NOT_SET
        flush()
    }

    companion object {
        fun applyGain(sample: Int, gain: Float): Int {
            if (gain == 1f) return sample
            val boosted = sample * gain
            val magnitude = abs(boosted)
            val knee = 0.8f
            val limited = if (magnitude <= knee) {
                boosted
            } else {
                val sign = if (boosted < 0) -1f else 1f
                sign * (knee + (1 - knee) * tanh((magnitude - knee) / (1 - knee)))
            }
            return (limited * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        }
    }
}
