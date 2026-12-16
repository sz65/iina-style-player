package com.iinastyle.player

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.iinastyle.player.asr.AsrAudioCapturer
import com.iinastyle.player.asr.AsrClient
import com.iinastyle.player.asr.AsrSegment
import com.iinastyle.player.data.SettingsRepository
import com.iinastyle.player.data.TranslatorSettings
import com.iinastyle.player.subtitle.SubtitleParser
import com.iinastyle.player.subtitle.SubtitleRepository
import com.iinastyle.player.subtitle.SubtitleState
import com.iinastyle.player.subtitle.TranslationCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AudioTrackInfo(
    val index: Int,
    val label: String,
    val language: String?,
    val selected: Boolean,
)

data class PlayerUiState(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val title: String = "",
    val videoUri: Uri? = null,
    val controlsVisible: Boolean = true,
    val sidebarVisible: Boolean = false,
    val settingsVisible: Boolean = false,
    val subtitlesEnabled: Boolean = true,
    val translationEnabled: Boolean = true,
    val playbackSpeed: Float = 1f,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val liveTranscribing: Boolean = false,
    val message: String? = null,
)

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    val settings: StateFlow<TranslatorSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, TranslatorSettings())

    private val subtitleRepository = SubtitleRepository(cache = TranslationCache(application))
    val subtitleState: StateFlow<SubtitleState> = subtitleRepository.state

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    private val asrClient = AsrClient()
    private val audioCapturer = AsrAudioCapturer { pcm ->
        if (_ui.value.liveTranscribing) asrClient.sendPcm(pcm)
    }

    private val renderersFactory = object : DefaultRenderersFactory(application) {
        override fun buildAudioSink(
            context: android.content.Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(audioCapturer.processor))
            .build()
    }

    val player: ExoPlayer = ExoPlayer.Builder(application, renderersFactory).build().apply {
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _ui.value = _ui.value.copy(isPlaying = isPlaying)
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshAudioTracks(tracks)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    _ui.value = _ui.value.copy(durationMs = duration.coerceAtLeast(0))
                    refreshAudioTracks(currentTracks)
                }
            }
        })
    }

    private var ticker: Job? = null

    init {
        viewModelScope.launch {
            settings.collect { subtitleRepository.updateSettings(it) }
        }
        startTicker()
    }

    fun openVideo(uri: Uri, title: String? = null) {
        stopLiveTranscription()
        subtitleRepository.clear()
        _ui.value = _ui.value.copy(
            videoUri = uri,
            title = title ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名视频",
            positionMs = 0,
            controlsVisible = true,
        )
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.playWhenReady = true
    }

    fun loadSubtitle(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        SubtitleParser.parse(input, uri.lastPathSegment ?: "")
                    } ?: emptyList()
                }
            }.onSuccess { cues ->
                subtitleRepository.load(cues, uri.lastPathSegment ?: "字幕")
                if (cues.isEmpty()) {
                    _ui.value = _ui.value.copy(message = "未解析到字幕内容")
                } else if (settings.value.autoTranslate && settings.value.apiKey.isNotBlank()) {
                    subtitleRepository.startTranslation(player.currentPosition)
                } else if (settings.value.apiKey.isBlank()) {
                    _ui.value = _ui.value.copy(message = "已加载 ${cues.size} 条字幕，填写 API Key 后可翻译")
                }
            }.onFailure {
                _ui.value = _ui.value.copy(message = "字幕读取失败: ${it.message}")
            }
        }
    }

    fun togglePlay() = if (player.isPlaying) player.pause() else player.play()

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceIn(0, player.duration.coerceAtLeast(0)))
        // 跳转后旧音频窗口已失效，重置流时间，避免识别结果落到旧时间轴。
        audioCapturer.reset()
        _ui.value = _ui.value.copy(positionMs = positionMs)
    }

    fun toggleLiveTranscription() {
        if (_ui.value.liveTranscribing) stopLiveTranscription() else startLiveTranscription()
    }

    fun startLiveTranscription() {
        val serverUrl = settings.value.asrServerUrl
        if (serverUrl.isBlank()) {
            _ui.value = _ui.value.copy(message = "请先在设置中填写 ASR 服务地址", settingsVisible = true)
            return
        }
        if (player.mediaItemCount == 0) {
            _ui.value = _ui.value.copy(message = "请先打开视频")
            return
        }
        subtitleRepository.clear()
        audioCapturer.reset()
        audioCapturer.enabled = true
        asrClient.connect(serverUrl, object : AsrClient.Listener {
            override fun onReady() {
                _ui.value = _ui.value.copy(liveTranscribing = true, message = "语音识别已连接，正在转写播放音频")
            }

            override fun onSegment(segment: AsrSegment) {
                // 服务端时间戳来自音频流，播放位置与流位置的差值即为映射偏移。
                val offset = player.currentPosition - audioCapturer.streamPositionMs()
                subtitleRepository.appendLiveCue(
                    startMs = (segment.startMs + offset).coerceAtLeast(0),
                    endMs = (segment.endMs + offset).coerceAtLeast(0),
                    text = segment.text,
                )
            }

            override fun onError(message: String) {
                _ui.value = _ui.value.copy(liveTranscribing = false, message = message)
                audioCapturer.enabled = false
            }

            override fun onClosed() {
                _ui.value = _ui.value.copy(liveTranscribing = false)
                audioCapturer.enabled = false
            }
        })
        _ui.value = _ui.value.copy(message = "正在连接语音识别服务…")
    }

    fun stopLiveTranscription() {
        audioCapturer.enabled = false
        asrClient.close()
        _ui.value = _ui.value.copy(liveTranscribing = false)
    }

    fun seekRelative(deltaMs: Long) = seekTo(player.currentPosition + deltaMs)

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        _ui.value = _ui.value.copy(playbackSpeed = speed)
    }

    fun toggleControls() {
        _ui.value = _ui.value.copy(controlsVisible = !_ui.value.controlsVisible)
    }

    fun showControls() {
        _ui.value = _ui.value.copy(controlsVisible = true)
    }

    fun toggleSidebar() {
        _ui.value = _ui.value.copy(sidebarVisible = !_ui.value.sidebarVisible)
    }

    fun showSettings(visible: Boolean) {
        _ui.value = _ui.value.copy(settingsVisible = visible)
    }

    fun toggleSubtitles() {
        _ui.value = _ui.value.copy(subtitlesEnabled = !_ui.value.subtitlesEnabled)
    }

    fun toggleTranslation() {
        val enabled = !_ui.value.translationEnabled
        _ui.value = _ui.value.copy(translationEnabled = enabled)
        if (enabled) startTranslation() else subtitleRepository.stopTranslation()
    }

    fun startTranslation() {
        if (settings.value.apiKey.isBlank()) {
            _ui.value = _ui.value.copy(message = "请先在设置中填写翻译 API Key", settingsVisible = true)
            return
        }
        subtitleRepository.startTranslation(player.currentPosition)
    }

    fun selectAudioTrack(track: AudioTrackInfo) {
        val selected = player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { group -> (0 until group.length).map { group to it } }
            .getOrNull(track.index) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(
                androidx.media3.common.TrackSelectionOverride(
                    selected.first.mediaTrackGroup,
                    selected.second,
                ),
            )
            .build()
        refreshAudioTracks(player.currentTracks)
    }

    private fun refreshAudioTracks(tracks: Tracks) {
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val result = mutableListOf<AudioTrackInfo>()
        audio.forEach { group ->
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                result += AudioTrackInfo(
                    index = result.size,
                    label = format.label ?: format.language ?: "音轨 ${result.size + 1}",
                    language = format.language,
                    selected = group.isTrackSelected(i),
                )
            }
        }
        _ui.value = _ui.value.copy(audioTracks = result)
    }

    fun updateSettings(transform: (TranslatorSettings) -> TranslatorSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun consumeMessage() {
        _ui.value = _ui.value.copy(message = null)
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                _ui.value = _ui.value.copy(
                    positionMs = player.currentPosition.coerceAtLeast(0),
                    durationMs = player.duration.coerceAtLeast(0),
                    bufferedMs = player.bufferedPosition.coerceAtLeast(0),
                )
                delay(200)
            }
        }
    }

    override fun onCleared() {
        ticker?.cancel()
        stopLiveTranscription()
        subtitleRepository.close()
        player.release()
        super.onCleared()
    }
}
