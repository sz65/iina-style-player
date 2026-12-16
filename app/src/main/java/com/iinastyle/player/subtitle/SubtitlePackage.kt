package com.iinastyle.player.subtitle

import kotlinx.serialization.Serializable

@Serializable
data class TimeRange(val startMs: Long, val endMs: Long) {
    init {
        require(startMs >= 0 && endMs >= startMs) { "invalid time range" }
    }
}

@Serializable
data class StoredSubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translated: String? = null,
)

/** 一个视频对应一个离线字幕包；processedRanges 包含没有识别出文字的成功请求，用于避免重复扣费。 */
@Serializable
data class SubtitlePackage(
    val version: Int = 1,
    val videoKey: String,
    val durationMs: Long = 0,
    val targetLanguage: String,
    val translationModel: String,
    val complete: Boolean = false,
    val cues: List<StoredSubtitleCue> = emptyList(),
    val processedRanges: List<TimeRange> = emptyList(),
)

fun SubtitlePackage.toSubtitleState(): SubtitleState {
    val cues = cues.map { SubtitleCue(it.index, it.startMs, it.endMs, it.text) }
    val translations = this.cues.mapNotNull { cue ->
        cue.translated?.let { cue.index to it }
    }.toMap()
    return SubtitleState(
        cues = cues,
        translations = translations,
        translatedCount = translations.size,
        fileName = "离线字幕包",
    )
}

/** 只要请求成功，无论是否有文本都记录处理区间；覆盖率超过 85% 即不再重复请求。 */
fun List<TimeRange>.isMostlyProcessed(startMs: Long, endMs: Long): Boolean {
    if (endMs <= startMs || isEmpty()) return false
    val duration = endMs - startMs
    val covered = filter { it.endMs > startMs && it.startMs < endMs }
        .sumOf { (minOf(it.endMs, endMs) - maxOf(it.startMs, startMs)).coerceAtLeast(0) }
    // 相邻区间可能重叠，先合并再计算，避免重叠导致覆盖率虚高。
    if (covered <= 0) return false
    val clipped = mapNotNull { range ->
        val start = maxOf(range.startMs, startMs)
        val end = minOf(range.endMs, endMs)
        if (end > start) TimeRange(start, end) else null
    }.sortedBy { it.startMs }
    var coveredDuration = 0L
    var current: TimeRange? = null
    clipped.forEach { range ->
        val existing = current
        if (existing == null || range.startMs > existing.endMs) {
            current?.let { coveredDuration += it.endMs - it.startMs }
            current = range
        } else {
            current = existing.copy(endMs = maxOf(existing.endMs, range.endMs))
        }
    }
    current?.let { coveredDuration += it.endMs - it.startMs }
    return coveredDuration * 100 >= duration * 85
}

fun List<TimeRange>.merge(range: TimeRange): List<TimeRange> {
    val result = mutableListOf<TimeRange>()
    // 用常规折叠合并，保持输出有序且不重叠。
    (this + range).sortedBy { it.startMs }.forEach { item ->
        val last = result.lastOrNull()
        if (last == null || item.startMs > last.endMs) result += item
        else result[result.lastIndex] = last.copy(endMs = maxOf(last.endMs, item.endMs))
    }
    return result
}

fun SubtitleState.toSrt(bilingual: Boolean = true): String {
    return cues.mapIndexed { position, cue ->
        val text = buildList {
            add(cue.text)
            if (bilingual) translations[cue.index]?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("\n")
        "${position + 1}\n${srtTimestamp(cue.startMs)} --> ${srtTimestamp(cue.endMs)}\n$text"
    }.joinToString("\n\n") + "\n"
}

internal fun srtTimestamp(ms: Long): String {
    val value = ms.coerceAtLeast(0)
    val h = value / 3_600_000
    val m = (value % 3_600_000) / 60_000
    val s = (value % 60_000) / 1000
    val millis = value % 1000
    return String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
}
