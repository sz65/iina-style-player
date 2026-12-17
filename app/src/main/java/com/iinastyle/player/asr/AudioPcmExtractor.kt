package com.iinastyle.player.asr

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.coroutineContext

data class PcmAudioChunk(val pcm: ByteArray, val startMs: Long, val endMs: Long)

/** 从视频容器解码音轨并切成约 6 秒的 16kHz mono PCM 块，供整部预处理使用。 */
class AudioPcmExtractor(private val context: Context) {

    suspend fun extract(
        uri: Uri,
        onProgress: (audioMs: Long) -> Unit,
        onChunk: suspend (PcmAudioChunk) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("视频中没有可解码的音轨")
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: error("无法读取音频格式")
            extractor.selectTrack(trackIndex)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val bufferInfo = MediaCodec.BufferInfo()
            val assembler = ChunkAssembler()
            var inputEnded = false
            var outputEnded = false

            while (!outputEnded) {
                coroutineContext.ensureActive()
                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val input = decoder.getInputBuffer(inputIndex) ?: continue
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            val pts = extractor.sampleTime
                            decoder.queueInputBuffer(inputIndex, 0, size, pts, 0)
                            onProgress((pts / 1000).coerceAtLeast(0))
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        decoder.outputFormat.let { changed ->
                            sampleRate = changed.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = changed.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outputIndex >= 0 -> {
                        val output = decoder.getOutputBuffer(outputIndex)
                        if (output != null && bufferInfo.size > 0) {
                            output.position(bufferInfo.offset)
                            output.limit(bufferInfo.offset + bufferInfo.size)
                            val bytes = ByteArray(bufferInfo.size)
                            output.get(bytes)
                            val encoding = if (decoder.outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                decoder.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            } else {
                                AudioFormat.ENCODING_PCM_16BIT
                            }
                            val pcm16 = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) floatToPcm16(bytes) else bytes
                            val mono = PcmResampler.toMono16k(pcm16, sampleRate, channels)
                            assembler.append(mono, bufferInfo.presentationTimeUs / 1000, onChunk)
                        }
                        val endOfStream = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                        if (endOfStream) outputEnded = true
                    }
                }
            }
            assembler.flush(onChunk)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private class ChunkAssembler {
        private val pending = ByteArrayOutputStream()
        private var basePtsMs: Long? = null
        private var chunkIndex = 0L

        suspend fun append(pcm: ByteArray, ptsMs: Long, emit: suspend (PcmAudioChunk) -> Unit) {
            if (basePtsMs == null) basePtsMs = ptsMs.coerceAtLeast(0)
            pending.write(pcm)
            while (pending.size() >= CHUNK_BYTES) emitChunk(CHUNK_BYTES, emit)
        }

        suspend fun flush(emit: suspend (PcmAudioChunk) -> Unit) {
            if (pending.size() >= MIN_CHUNK_BYTES) emitChunk(pending.size(), emit)
            pending.reset()
        }

        private suspend fun emitChunk(size: Int, emit: suspend (PcmAudioChunk) -> Unit) {
            val all = pending.toByteArray()
            val startMs = (basePtsMs ?: 0) + chunkIndex * CHUNK_MILLIS
            val pcm = all.copyOfRange(0, size)
            pending.reset()
            if (size < all.size) pending.write(all, size, all.size - size)
            chunkIndex++
            emit(PcmAudioChunk(pcm, startMs, startMs + size / BYTES_PER_MS))
        }
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
        private const val CHUNK_MILLIS = 6000L
        private const val BYTES_PER_MS = PcmResampler.TARGET_SAMPLE_RATE * 2 / 1000
        private val CHUNK_BYTES = (CHUNK_MILLIS * BYTES_PER_MS).toInt()
        private val MIN_CHUNK_BYTES = BYTES_PER_MS * 800

        internal fun floatToPcm16(input: ByteArray): ByteArray {
            val output = ByteArray(input.size / 2)
            var i = 0
            while (i + 3 < input.size) {
                val bits = (input[i].toInt() and 0xFF) or
                    ((input[i + 1].toInt() and 0xFF) shl 8) or
                    ((input[i + 2].toInt() and 0xFF) shl 16) or
                    ((input[i + 3].toInt() and 0xFF) shl 24)
                val value = (java.lang.Float.intBitsToFloat(bits).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
                val out = i / 2
                output[out] = (value and 0xFF).toByte()
                output[out + 1] = ((value shr 8) and 0xFF).toByte()
                i += 4
            }
            return output
        }
    }
}
