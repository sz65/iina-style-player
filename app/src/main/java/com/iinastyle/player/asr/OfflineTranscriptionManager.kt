package com.iinastyle.player.asr

import com.iinastyle.player.data.TranslatorSettings
import com.iinastyle.player.subtitle.TimeRange
import com.iinastyle.player.subtitle.isMostlyProcessed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

data class PreprocessState(
    val running: Boolean = false,
    val audioPositionMs: Long = 0,
    val durationMs: Long = 0,
    val processedChunks: Int = 0,
    val recognizedCount: Int = 0,
    val completed: Boolean = false,
    val error: String? = null,
) {
    val progress: Float
        get() = if (durationMs > 0) (audioPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** 一次性处理整部视频；观看阶段直接挂载生成的离线字幕，不走实时识别。 */
class OfflineTranscriptionManager(
    context: android.content.Context,
    private val client: CloudAsrClient = CloudAsrClient(),
    private val extractor: AudioPcmExtractor = AudioPcmExtractor(context),
    private val onSegment: (AsrSegment) -> Unit,
    private val onProcessed: (TimeRange) -> Unit,
    private val onCompleted: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val _state = MutableStateFlow(PreprocessState())
    val state: StateFlow<PreprocessState> = _state.asStateFlow()

    fun start(
        uri: android.net.Uri,
        durationMs: Long,
        settings: TranslatorSettings,
        existingRanges: List<TimeRange>,
    ) {
        cancel()
        _state.value = PreprocessState(running = true, durationMs = durationMs)
        job = scope.launch {
            runCatching { transcribe(uri, settings, existingRanges, settings.asrConcurrency.coerceIn(1, 8)) }
                .onSuccess {
                    _state.update { it.copy(running = false, completed = true, audioPositionMs = durationMs) }
                    onCompleted()
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _state.update { it.copy(running = false, error = error.message ?: "整部字幕生成失败") }
                }
        }
    }

    private suspend fun transcribe(
        uri: android.net.Uri,
        settings: TranslatorSettings,
        existingRanges: List<TimeRange>,
        concurrency: Int,
    ) = coroutineScope {
        val queue = Channel<PcmAudioChunk>(capacity = 8)
        val processed = AtomicInteger(0)
        val recognized = AtomicInteger(0)
        val workers = (1..concurrency).map {
            async {
                for (chunk in queue) {
                    if (existingRanges.isMostlyProcessed(chunk.startMs, chunk.endMs)) continue
                    if (WavEncoder.averageAmplitude(chunk.pcm) < SILENCE_THRESHOLD) {
                        onProcessed(TimeRange(chunk.startMs, chunk.endMs))
                        _state.update { it.copy(processedChunks = processed.incrementAndGet()) }
                        continue
                    }
                    val text = transcribeWithRetry(chunk.pcm, settings)
                    onProcessed(TimeRange(chunk.startMs, chunk.endMs))
                    if (text.isNotBlank()) {
                        recognized.incrementAndGet()
                        onSegment(AsrSegment(chunk.startMs, chunk.endMs, text))
                    }
                    _state.update {
                        it.copy(
                            processedChunks = processed.incrementAndGet(),
                            recognizedCount = recognized.get(),
                        )
                    }
                }
            }
        }
        try {
            extractor.extract(
                uri = uri,
                onProgress = { position -> _state.update { it.copy(audioPositionMs = position) } },
                onChunk = { chunk -> queue.send(chunk) },
            )
        } finally {
            queue.close()
        }
        workers.awaitAll()
    }

    private suspend fun transcribeWithRetry(pcm: ByteArray, settings: TranslatorSettings): String {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                return client.transcribe(pcm, settings).trim()
            } catch (error: Exception) {
                lastError = error
                if (attempt < 2) delay(600L * (attempt + 1))
            }
        }
        throw lastError ?: IllegalStateException("ASR 请求失败")
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.update { it.copy(running = false) }
    }

    fun clearResult() {
        if (!_state.value.running) _state.value = PreprocessState()
    }

    fun close() {
        cancel()
        scope.cancel()
    }

    private companion object {
        const val SILENCE_THRESHOLD = 180.0
    }
}
