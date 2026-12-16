package com.iinastyle.player.subtitle

/** 普通字幕严格按时间轴；实时 ASR 在说话间隙保持最新一条，避免画面频繁无字幕。 */
fun selectVisibleCue(state: SubtitleState, positionMs: Long, isTranscribing: Boolean): SubtitleCue? {
    state.cues.firstOrNull { it.contains(positionMs) }?.let { return it }
    val liveSession = isTranscribing || state.fileName == "实时语音识别"
    return if (liveSession) state.cues.lastOrNull { it.startMs <= positionMs } else null
}
