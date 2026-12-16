package com.iinastyle.player.asr

import com.iinastyle.player.data.TranslatorSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

private const val CHUNK_MILLIS = 3000L
private const val SILENCE_THRESHOLD = 180.0

private data class AudioChunk(
    val pcm: ByteArray,
    val startMs: Long,
    val endMs: Long,
)

/**
 * 将连续 PCM 切成 3 秒片段并串行请求云端 ASR。
 * 队列最多保留两块，识别速度跟不上时丢弃最旧片段，避免延迟无限累积。
 */
class AsrStreamController(
    private val client: CloudAsrClient = CloudAsrClient(),
    private val onSegment: (AsrSegment) -> Unit,
    private val onError: (String) -> Unit,
    private val shouldTranscribe: (startMs: Long, endMs: Long) -> Boolean = { _, _ -> true },
    private val onProcessed: (startMs: Long, endMs: Long) -> Unit = { _, _ -> },
) {
    private val bytesPerMs = PcmResampler.TARGET_SAMPLE_RATE * 2 / 1000
    private val chunkBytes = (CHUNK_MILLIS * bytesPerMs).toInt()
    private val buffer = ByteArrayOutputStream()
    private val lock = Object()
    private var consumedBytes = 0L
    private var scope: CoroutineScope? = null
    private var worker: Job? = null
    private var queue: Channel<AudioChunk>? = null

    @Volatile
    var running: Boolean = false
        private set

    fun start(settings: TranslatorSettings) {
        stop()
        running = true
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        val newQueue = Channel<AudioChunk>(capacity = 2, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        queue = newQueue
        worker = newScope.launch {
            for (chunk in newQueue) {
                if (WavEncoder.averageAmplitude(chunk.pcm) < SILENCE_THRESHOLD) continue
                if (!shouldTranscribe(chunk.startMs, chunk.endMs)) continue
                try {
                    val text = client.transcribe(chunk.pcm, settings).trim()
                    // 空文本也说明该区间已成功处理，重播时同样无需请求。
                    onProcessed(chunk.startMs, chunk.endMs)
                    if (text.isNotEmpty()) onSegment(AsrSegment(chunk.startMs, chunk.endMs, text))
                } catch (e: Exception) {
                    onError(e.message ?: "语音识别失败")
                }
            }
        }
    }

    /** 由音频渲染线程调用，不能挂起，也不能执行网络请求。 */
    fun append(pcm: ByteArray) {
        if (!running || pcm.isEmpty()) return
        synchronized(lock) {
            buffer.write(pcm)
            while (buffer.size() >= chunkBytes) {
                val all = buffer.toByteArray()
                val chunk = all.copyOfRange(0, chunkBytes)
                buffer.reset()
                buffer.write(all, chunkBytes, all.size - chunkBytes)
                val startMs = consumedBytes / bytesPerMs
                consumedBytes += chunkBytes
                val endMs = consumedBytes / bytesPerMs
                queue?.trySend(AudioChunk(chunk, startMs, endMs))
            }
        }
    }

    fun stop() {
        running = false
        worker?.cancel()
        queue?.close()
        queue = null
        worker = null
        scope?.cancel()
        scope = null
        synchronized(lock) {
            buffer.reset()
            consumedBytes = 0L
        }
    }
}
