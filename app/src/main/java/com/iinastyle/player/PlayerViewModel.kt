package com.iinastyle.player

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.Observer
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.iinastyle.player.asr.AsrAudioCapturer
import com.iinastyle.player.asr.AsrSegment
import com.iinastyle.player.asr.AsrStreamController
import com.iinastyle.player.asr.PreprocessWorker
import com.iinastyle.player.asr.PreprocessState
import com.iinastyle.player.data.SettingsRepository
import com.iinastyle.player.data.TranslatorSettings
import com.iinastyle.player.player.GainAudioProcessor
import com.iinastyle.player.player.PlaybackSpeeds
import com.iinastyle.player.subtitle.StoredSubtitleCue
import com.iinastyle.player.subtitle.SubtitlePackage
import com.iinastyle.player.subtitle.SubtitlePackageStore
import com.iinastyle.player.subtitle.SubtitleParser
import com.iinastyle.player.subtitle.SubtitleRepository
import com.iinastyle.player.subtitle.SubtitleState
import com.iinastyle.player.subtitle.TimeRange
import com.iinastyle.player.subtitle.TranslationCache
import com.iinastyle.player.subtitle.isMostlyProcessed
import com.iinastyle.player.subtitle.merge
import com.iinastyle.player.subtitle.toSrt
import com.iinastyle.player.subtitle.toSubtitleState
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
    val isLongPressing: Boolean = false,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val liveTranscribing: Boolean = false,
    val offlineSubtitleLoaded: Boolean = false,
    val offlineCueCount: Int = 0,
    val message: String? = null,
)

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    val settings: StateFlow<TranslatorSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, TranslatorSettings())

    private val subtitleRepository = SubtitleRepository(cache = TranslationCache(application))
    val subtitleState: StateFlow<SubtitleState> = subtitleRepository.state
    private val packageStore = SubtitlePackageStore(application)
    private var currentVideoKey: String? = null
    private var processedRanges: List<TimeRange> = emptyList()
    private var packageComplete = false
    private var persistJob: Job? = null

    private val _ui = MutableStateFlow(PlayerUiState())
    val ui: StateFlow<PlayerUiState> = _ui.asStateFlow()

    private var asrController: AsrStreamController? = null
    private val _preprocessState = MutableStateFlow(PreprocessState())
    val preprocessState: StateFlow<PreprocessState> = _preprocessState.asStateFlow()
    private val workManager = WorkManager.getInstance(application)
    private var preprocessObserver: Pair<androidx.lifecycle.LiveData<List<WorkInfo>>, Observer<List<WorkInfo>>>? = null
    private var lastPackageRefresh = 0L
    private val audioCapturer = AsrAudioCapturer { pcm ->
        if (_ui.value.liveTranscribing) asrController?.append(pcm)
    }
    private val gainProcessor = GainAudioProcessor()

    private val renderersFactory = object : DefaultRenderersFactory(application) {
        override fun buildAudioSink(
            context: android.content.Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink = DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(audioCapturer.processor, gainProcessor))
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
                if (playbackState == Player.STATE_ENDED && subtitleRepository.state.value.cues.isNotEmpty()) {
                    packageComplete = true
                    schedulePersist()
                }
            }
        })
    }

    private var ticker: Job? = null
    private var controlsHideJob: Job? = null
    private var speedBeforeLongPress = 1f

    init {
        viewModelScope.launch {
            settings.collect {
                subtitleRepository.updateSettings(it)
                gainProcessor.gain = it.volumeGainPercent / 100f
            }
        }
        viewModelScope.launch {
            subtitleRepository.state.collect { state ->
                if (state.cues.isNotEmpty() && currentVideoKey != null) schedulePersist()
            }
        }
        startTicker()
    }

    fun openVideo(uri: Uri, title: String? = null) {
        endLongPressPlayback()
        stopLiveTranscription()
        _preprocessState.value = PreprocessState()
        persistJob?.cancel()
        subtitleRepository.clear()
        currentVideoKey = null
        processedRanges = emptyList()
        packageComplete = false
        _ui.value = _ui.value.copy(
            videoUri = uri,
            title = title ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名视频",
            positionMs = 0,
            controlsVisible = true,
            offlineSubtitleLoaded = false,
            offlineCueCount = 0,
        )
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.playWhenReady = true
        scheduleControlsHide()
        viewModelScope.launch { loadOfflinePackage(uri) }
    }

    private suspend fun loadOfflinePackage(uri: Uri) {
        val key = packageStore.videoKey(uri)
        if (_ui.value.videoUri != uri) return
        currentVideoKey = key
        val saved = packageStore.load(key)
        processedRanges = saved?.processedRanges ?: emptyList()
        packageComplete = saved?.complete ?: false
        if (saved == null || saved.cues.isEmpty()) {
            schedulePersist()
            return
        }
        val savedState = saved.toSubtitleState()
        val translationMatches = saved.targetLanguage == settings.value.targetLanguage &&
            saved.translationModel == settings.value.model
        val translations = if (translationMatches) savedState.translations else emptyMap()
        subtitleRepository.load(savedState.cues, "离线字幕包", translations)
        _ui.value = _ui.value.copy(
            offlineSubtitleLoaded = true,
            offlineCueCount = saved.cues.size,
            message = "已加载 ${saved.cues.size} 条离线字幕，已识别区间不会重复扣费",
        )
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

    fun togglePlay() {
        endLongPressPlayback()
        if (player.isPlaying) {
            player.pause()
            controlsHideJob?.cancel()
        } else {
            player.play()
            scheduleControlsHide()
        }
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceIn(0, player.duration.coerceAtLeast(0)))
        // 跳转后旧音频窗口已失效，重置流时间，避免识别结果落到旧时间轴。
        audioCapturer.reset()
        _ui.value = _ui.value.copy(positionMs = positionMs)
        scheduleControlsHide()
    }

    fun toggleLiveTranscription() {
        if (_ui.value.liveTranscribing) stopLiveTranscription() else startLiveTranscription()
    }

    fun startPreprocess() {
        val current = settings.value
        val uri = _ui.value.videoUri
        if (current.asrApiKey.isBlank() && current.apiKey.isBlank()) {
            _ui.value = _ui.value.copy(message = "请先在设置中填写 DeepSeek API Key", settingsVisible = true)
            return
        }
        if (uri == null) {
            _ui.value = _ui.value.copy(message = "请先打开视频")
            return
        }
        stopLiveTranscription()
        player.pause()
        viewModelScope.launch {
            val key = currentVideoKey ?: packageStore.videoKey(uri).also { currentVideoKey = it }
            val request = OneTimeWorkRequest.Builder(PreprocessWorker::class.java)
                .setInputData(
                    workDataOf(
                        PreprocessWorker.KEY_URI to uri.toString(),
                        PreprocessWorker.KEY_DURATION_MS to _ui.value.durationMs,
                    ),
                )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .addTag("subtitle-preprocess")
                .build()
            workManager.enqueueUniqueWork(preprocessWorkName(key), ExistingWorkPolicy.REPLACE, request)
            observePreprocess(key)
            _preprocessState.value = PreprocessState(running = true, durationMs = _ui.value.durationMs)
        }
    }

    private fun observePreprocess(key: String) {
        preprocessObserver?.let { (liveData, observer) -> liveData.removeObserver(observer) }
        val liveData = workManager.getWorkInfosForUniqueWorkLiveData(preprocessWorkName(key))
        val observer = Observer<List<WorkInfo>> { infos ->
            val info = infos?.firstOrNull() ?: return@Observer
            val progress = info.progress
            _preprocessState.value = PreprocessState(
                running = info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING,
                audioPositionMs = progress.getLong("audio_position_ms", 0),
                durationMs = progress.getLong("duration_ms", _ui.value.durationMs),
                processedChunks = progress.getInt("processed_chunks", 0),
                recognizedCount = progress.getInt("recognized_count", 0),
                completed = info.state == WorkInfo.State.SUCCEEDED,
                error = info.outputData.getString("error"),
            )
            val now = System.currentTimeMillis()
            if (info.state == WorkInfo.State.SUCCEEDED || now - lastPackageRefresh > 3000) {
                lastPackageRefresh = now
                viewModelScope.launch { refreshOfflineSubtitles(info.state == WorkInfo.State.SUCCEEDED) }
            }
        }
        preprocessObserver = liveData to observer
        liveData.observeForever(observer)
    }

    private suspend fun refreshOfflineSubtitles(completed: Boolean) {
        val key = currentVideoKey ?: return
        val saved = packageStore.load(key) ?: return
        val state = saved.toSubtitleState()
        subtitleRepository.load(state.cues, state.fileName, state.translations)
        processedRanges = saved.processedRanges
        packageComplete = saved.complete
        if (completed) {
            _ui.value = _ui.value.copy(
                offlineSubtitleLoaded = true,
                offlineCueCount = saved.cues.size,
                message = "整部字幕已生成，可离线观看",
            )
        }
    }

    private fun preprocessWorkName(key: String) = "subtitle-preprocess-$key"

    fun cancelPreprocess() {
        currentVideoKey?.let { workManager.cancelUniqueWork(preprocessWorkName(it)) }
        _preprocessState.value = _preprocessState.value.copy(running = false)
    }

    fun dismissPreprocess() {
        _preprocessState.value = PreprocessState()
    }

    fun startLiveTranscription() {
        val current = settings.value
        if (current.asrApiKey.isBlank() && current.apiKey.isBlank()) {
            _ui.value = _ui.value.copy(message = "请先在设置中填写 DeepSeek API Key", settingsVisible = true)
            return
        }
        if (player.mediaItemCount == 0) {
            _ui.value = _ui.value.copy(message = "请先打开视频")
            return
        }
        subtitleRepository.clear()
        audioCapturer.reset()
        asrController = AsrStreamController(
            onSegment = { segment ->
                val range = mapStreamRange(segment.startMs, segment.endMs)
                subtitleRepository.appendLiveCue(range.startMs, range.endMs, segment.text)
            },
            onError = { message -> _ui.value = _ui.value.copy(message = message) },
            shouldTranscribe = { startMs, endMs ->
                val range = mapStreamRange(startMs, endMs)
                val cueRanges = subtitleRepository.state.value.cues.map { TimeRange(it.startMs, it.endMs) }
                val knownRanges = processedRanges + cueRanges
                !knownRanges.isMostlyProcessed(range.startMs, range.endMs)
            },
            onProcessed = { startMs, endMs ->
                processedRanges = processedRanges.merge(mapStreamRange(startMs, endMs))
                schedulePersist()
            },
        ).also { it.start(current) }
        audioCapturer.enabled = true
        _ui.value = _ui.value.copy(
            liveTranscribing = true,
            message = "云端语音识别已开启，正在转写播放音频",
        )
    }

    fun stopLiveTranscription() {
        audioCapturer.enabled = false
        asrController?.stop()
        asrController = null
        _ui.value = _ui.value.copy(liveTranscribing = false)
        schedulePersist()
    }

    private fun mapStreamRange(startMs: Long, endMs: Long): TimeRange {
        // 使用 ticker 已发布的播放位置，避免在 ASR 工作线程直接访问 ExoPlayer。
        val offset = _ui.value.positionMs - audioCapturer.streamPositionMs()
        val duration = _ui.value.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        val start = (startMs + offset).coerceIn(0, duration)
        val end = (endMs + offset).coerceIn(start, duration)
        return TimeRange(start, end)
    }

    private fun schedulePersist() {
        val key = currentVideoKey ?: return
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(700)
            val state = subtitleRepository.state.value
            if (state.cues.isEmpty() && processedRanges.isEmpty()) return@launch
            val currentSettings = settings.value
            val value = SubtitlePackage(
                videoKey = key,
                durationMs = _ui.value.durationMs,
                targetLanguage = currentSettings.targetLanguage,
                translationModel = currentSettings.model,
                complete = packageComplete,
                cues = state.cues.map { cue ->
                    StoredSubtitleCue(
                        index = cue.index,
                        startMs = cue.startMs,
                        endMs = cue.endMs,
                        text = cue.text,
                        translated = state.translations[cue.index],
                    )
                },
                processedRanges = processedRanges,
            )
            packageStore.save(value)
        }
    }

    fun exportSubtitle(destination: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val content = subtitleRepository.state.value.toSrt(settings.value.bilingual)
                    getApplication<Application>().contentResolver.openOutputStream(destination)?.use {
                        it.write(content.toByteArray(Charsets.UTF_8))
                    } ?: error("无法打开导出位置")
                }
            }.onSuccess {
                _ui.value = _ui.value.copy(message = "双语 SRT 已导出")
            }.onFailure {
                _ui.value = _ui.value.copy(message = "导出失败: ${it.message}")
            }
        }
    }

    fun seekRelative(deltaMs: Long) = seekTo(player.currentPosition + deltaMs)

    fun cyclePlaybackSpeed() {
        if (_ui.value.isLongPressing) return
        setSpeed(PlaybackSpeeds.nextPlayback(_ui.value.playbackSpeed))
    }

    fun startLongPressPlayback() {
        val current = _ui.value
        if (current.isLongPressing || current.videoUri == null) return
        speedBeforeLongPress = player.playbackParameters.speed
        _ui.value = current.copy(isLongPressing = true)
        setSpeed(PlaybackSpeeds.boostFor(speedBeforeLongPress))
    }

    fun endLongPressPlayback() {
        if (!_ui.value.isLongPressing) return
        _ui.value = _ui.value.copy(isLongPressing = false)
        setSpeed(speedBeforeLongPress)
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        _ui.value = _ui.value.copy(playbackSpeed = speed)
    }

    fun toggleControls() {
        if (_ui.value.controlsVisible) {
            controlsHideJob?.cancel()
            _ui.value = _ui.value.copy(controlsVisible = false)
        } else {
            showControls()
        }
    }

    fun showControls() {
        _ui.value = _ui.value.copy(controlsVisible = true)
        scheduleControlsHide()
    }

    private fun scheduleControlsHide() {
        controlsHideJob?.cancel()
        controlsHideJob = viewModelScope.launch {
            delay(4000)
            if (player.isPlaying && !_ui.value.sidebarVisible && !_ui.value.settingsVisible && !preprocessState.value.running) {
                _ui.value = _ui.value.copy(controlsVisible = false)
            }
        }
    }

    fun toggleSidebar() {
        val opening = !_ui.value.sidebarVisible
        _ui.value = _ui.value.copy(
            sidebarVisible = opening,
            controlsVisible = !opening,
        )
        if (!opening) scheduleControlsHide() else controlsHideJob?.cancel()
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

    fun closeVideo() {
        endLongPressPlayback()
        stopLiveTranscription()
        preprocessObserver?.let { (liveData, observer) -> liveData.removeObserver(observer) }
        preprocessObserver = null
        player.stop()
        player.clearMediaItems()
        subtitleRepository.clear()
        currentVideoKey = null
        processedRanges = emptyList()
        _ui.value = PlayerUiState()
    }

    fun showMessage(message: String) {
        _ui.value = _ui.value.copy(message = message)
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
        controlsHideJob?.cancel()
        stopLiveTranscription()
        preprocessObserver?.let { (liveData, observer) -> liveData.removeObserver(observer) }
        preprocessObserver = null
        subtitleRepository.close()
        player.release()
        super.onCleared()
    }
}
