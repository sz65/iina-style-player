package com.iinastyle.player.subtitle

import com.iinastyle.player.data.TranslatorSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class SubtitleState(
    val cues: List<SubtitleCue> = emptyList(),
    val translations: Map<Int, String> = emptyMap(),
    val isTranslating: Boolean = false,
    val translatedCount: Int = 0,
    val error: String? = null,
    val fileName: String = "",
) {
    val hasSubtitle: Boolean get() = cues.isNotEmpty()
}

/**
 * 字幕与翻译调度中心。
 * 优先翻译播放位置附近的条目，再向前后扩展；同一批任务可取消，换片时不泄漏请求。
 */
class SubtitleRepository(
    private val translator: SubtitleTranslator = SubtitleTranslator(),
    private val cache: TranslationCache,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(SubtitleState())
    val state: StateFlow<SubtitleState> = _state.asStateFlow()

    private var translateJob: Job? = null
    private var settings: TranslatorSettings = TranslatorSettings()
    private var nextLiveIndex = 1_000_000

    fun updateSettings(value: TranslatorSettings) {
        settings = value
    }

    suspend fun load(
        cues: List<SubtitleCue>,
        fileName: String,
        storedTranslations: Map<Int, String> = emptyMap(),
    ) = withContext(Dispatchers.Default) {
        translateJob?.cancel()
        _state.value = SubtitleState(
            cues = cues,
            translations = storedTranslations,
            translatedCount = storedTranslations.size,
            fileName = fileName,
        )
        val keys = cues.associate { it.index to cacheKey(it.text) }
        val cached = cache.getMany(keys.values.toList())
        val byIndex = mutableMapOf<Int, String>()
        cues.forEach { cue ->
            keys[cue.index]?.let { key -> cached[key]?.let { byIndex[cue.index] = it } }
        }
        if (byIndex.isNotEmpty()) {
            _state.update {
                val merged = it.translations + byIndex
                it.copy(translations = merged, translatedCount = merged.size)
            }
        }
    }

    fun clear() {
        translateJob?.cancel()
        _state.value = SubtitleState()
    }

    /** 从 positionMs 附近开始，按批次并发翻译整份字幕。 */
    fun startTranslation(positionMs: Long = 0L) {
        if (_state.value.cues.isEmpty()) return
        translateJob?.cancel()
        translateJob = scope.launch { translateAll(positionMs) }
    }

    fun stopTranslation() {
        translateJob?.cancel()
        _state.update { it.copy(isTranslating = false) }
    }

    private suspend fun translateAll(positionMs: Long) {
        val cues = _state.value.cues
        val done = _state.value.translations.keys
        val pending = cues.filter { it.index !in done && it.text.isNotBlank() }
        if (pending.isEmpty()) return

        _state.update { it.copy(isTranslating = true, error = null) }
        val ordered = pending.sortedBy { kotlin.math.abs(it.startMs - positionMs) }
        val batches = ordered.chunked(settings.batchSize)
        val semaphore = Semaphore(settings.concurrency)

        try {
            coroutineScope {
                batches.map { batch ->
                    async {
                        semaphore.withPermit {
                            translateWithRetry(batch)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            _state.update { it.copy(isTranslating = false) }
        }
    }

    private suspend fun translateWithRetry(batch: List<SubtitleCue>) {
        repeat(3) { attempt ->
            try {
                translateBatch(batch)
                return
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == 2) {
                    // 批量失败时降级为单条，避免一条脏数据拖垮整批。
                    if (batch.size > 1) {
                        batch.forEach { cue -> runCatching { translateBatch(listOf(cue)) } }
                    } else {
                        _state.update { it.copy(error = e.message ?: "翻译失败") }
                    }
                } else {
                    delay(800L * (attempt + 1))
                }
            }
        }
    }

    private suspend fun translateBatch(batch: List<SubtitleCue>) {
        val texts = batch.map { it.text }
        val keys = texts.map { cacheKey(it) }
        val cached = cache.getMany(keys)
        val missing = texts.indices.filter { cached[keys[it]] == null }

        if (missing.isNotEmpty()) {
            val result = translator.translateBatch(missing.map { texts[it] }, settings)
            missing.forEachIndexed { i, sourceIndex ->
                cache.put(keys[sourceIndex], result[i])
            }
        }

        val updates = mutableMapOf<Int, String>()
        batch.forEachIndexed { i, cue ->
            val value = cached[keys[i]] ?: cache.get(keys[i])
            if (!value.isNullOrBlank()) updates[cue.index] = value
        }
        if (updates.isNotEmpty()) {
            _state.update {
                val merged = it.translations + updates
                it.copy(translations = merged, translatedCount = merged.size)
            }
        }
    }

    private fun cacheKey(text: String): String =
        TranslationCache.key(text, settings.model, settings.targetLanguage)

    /** 追加一条 ASR 实时字幕，并立即翻译该条，不等待整批任务。 */
    fun appendLiveCue(startMs: Long, endMs: Long, text: String, sourceName: String = "实时语音识别") {
        if (text.isBlank()) return
        val index = nextLiveIndex++
        val cue = SubtitleCue(index, startMs, endMs.coerceAtLeast(startMs + 500), text.trim())
        _state.update { current ->
            val cues = (current.cues.filterNot { it.index == index } + cue).sortedBy { it.startMs }
            current.copy(cues = cues, fileName = current.fileName.ifBlank { sourceName })
        }
        if (settings.apiKey.isNotBlank()) {
            scope.launch { runCatching { translateBatch(listOf(cue)) } }
        }
    }

    fun currentCue(positionMs: Long): SubtitleCue? {
        val cues = _state.value.cues
        if (cues.isEmpty()) return null
        val index = cues.binarySearch { it.startMs.compareTo(positionMs) }
        val candidate = if (index >= 0) index else (-index - 2).coerceAtLeast(0)
        return cues.getOrNull(candidate)?.takeIf { it.contains(positionMs) }
    }

    fun close() {
        translateJob?.cancel()
        scope.cancel()
    }
}
