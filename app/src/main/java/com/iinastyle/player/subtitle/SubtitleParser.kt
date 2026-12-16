package com.iinastyle.player.subtitle

import java.io.InputStream
import java.nio.charset.Charset

/**
 * 支持 SRT / WebVTT。字幕文件在移动端来源复杂，先做 BOM 与 GBK 回退，
 * 再统一时间轴为毫秒，避免各解析分支重复处理编码问题。
 */
object SubtitleParser {

    // UTF-8 解码失败时 JDK 会插入 U+FFFD。用码点构造，源码保持纯 ASCII。
    private val replacementChar: Char = 0xFFFD.toChar()

    // 必须先匹配带小时的形式，否则 mm:ss.mmm 会被误读为 hh:mm，导致时间轴整体偏移。
    private val fullTimePattern = Regex("""(\d+):(\d{2}):(\d{2})[.,](\d{1,3})""")
    private val shortTimePattern = Regex("""(\d{1,3}):(\d{2})(?:[.,](\d{1,3}))?""")

    fun parse(bytes: ByteArray, fileName: String = ""): List<SubtitleCue> {
        val text = decode(bytes)
        val isVtt = fileName.endsWith(".vtt", ignoreCase = true) || text.trimStart().startsWith("WEBVTT")
        return if (isVtt) parseVtt(text) else parseSrt(text)
    }

    fun parse(input: InputStream, fileName: String = ""): List<SubtitleCue> =
        parse(input.readBytes(), fileName)

    internal fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        // UTF-8 解码失败会留下替换字符，此时按国内常见 GBK 字幕重试。
        return if (utf8.contains(replacementChar)) String(bytes, Charset.forName("GBK")) else utf8
    }

    private fun parseSrt(text: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val blocks = text.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n{2,}"))
        var fallbackIndex = 0
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIndex < 0) continue
            val times = parseTimeRange(lines[timeLineIndex]) ?: continue
            val index = lines.getOrNull(0)?.trim()?.toIntOrNull() ?: ++fallbackIndex
            val body = lines.drop(timeLineIndex + 1).joinToString("\n") { cleanText(it) }.trim()
            if (body.isEmpty()) continue
            cues += SubtitleCue(index, times.first, times.second, body)
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseVtt(text: String): List<SubtitleCue> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val cues = mutableListOf<SubtitleCue>()
        var index = 0
        for (block in normalized.split(Regex("\n{2,}"))) {
            val lines = block.lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIndex < 0) continue
            val times = parseTimeRange(lines[timeLineIndex]) ?: continue
            val body = lines.drop(timeLineIndex + 1).joinToString("\n") { cleanText(it) }.trim()
            if (body.isEmpty()) continue
            cues += SubtitleCue(++index, times.first, times.second, body)
        }
        return cues.sortedBy { it.startMs }
    }

    internal fun parseTimeRange(line: String): Pair<Long, Long>? {
        val parts = line.split("-->")
        if (parts.size < 2) return null
        val start = parseTimestamp(parts[0]) ?: return null
        // 结束时间后可能带 VTT 的位置参数，只取时间部分。
        val end = parseTimestamp(parts[1].trim().substringBefore(' ')) ?: return null
        return start to end
    }

    internal fun parseTimestamp(raw: String): Long? {
        val text = raw.trim()
        fullTimePattern.find(text)?.let { match ->
            val h = match.groupValues[1].toLong()
            val m = match.groupValues[2].toLong()
            val s = match.groupValues[3].toLong()
            val ms = match.groupValues[4].padEnd(3, '0').take(3).toLong()
            return ((h * 60 + m) * 60 + s) * 1000 + ms
        }
        // WebVTT 允许省略小时，写作 mm:ss.mmm 甚至裸的 mm:ss。
        val match = shortTimePattern.find(text) ?: return null
        val m = match.groupValues[1].toLong()
        val s = match.groupValues[2].toLong()
        val ms = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return (m * 60 + s) * 1000 + ms
    }

    private fun cleanText(line: String): String = line
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("""\{[^}]*}"""), "")
        .trim()

    fun formatTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0)) / 1000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", m, s)
        }
    }
}
