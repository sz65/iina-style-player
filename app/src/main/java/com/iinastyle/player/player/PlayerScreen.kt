package com.iinastyle.player.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.iinastyle.player.PlayerViewModel
import com.iinastyle.player.settings.SettingsScreen
import com.iinastyle.player.sidebar.SidebarDrawer
import com.iinastyle.player.subtitle.SubtitleOverlay
import com.iinastyle.player.subtitle.selectVisibleCue

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(viewModel: PlayerViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val subtitle by viewModel.subtitleState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val preprocess by viewModel.preprocessState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val subtitlePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::loadSubtitle) }
    val subtitleExporter = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/x-subrip"),
    ) { uri -> uri?.let(viewModel::exportSubtitle) }

    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> viewModel.player.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            ui.settingsVisible -> viewModel.showSettings(false)
            ui.sidebarVisible -> viewModel.toggleSidebar()
            else -> viewModel.closeVideo()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Color.Black,
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black)
                .pointerInput(viewModel) {
                    detectTapGestures(
                        onPress = {
                            tryAwaitRelease()
                            viewModel.endLongPressPlayback()
                        },
                        onTap = { viewModel.toggleControls() },
                        onLongPress = { viewModel.startLongPressPlayback() },
                    )
                },
        ) {
            val drawerWidth = if (maxWidth < 600.dp) maxWidth else minOf(360.dp, maxWidth * 0.55f)
            val drawerFullScreen = maxWidth < 600.dp
            AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        // 字幕统一由 Compose 层渲染，避免与 PlayerView 内置字幕重复。
                        subtitleView?.visibility = android.view.View.GONE
                        player = viewModel.player
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            if (ui.videoUri == null) {
                Text(
                    "从首页选择视频开始播放",
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            val cue = if (ui.subtitlesEnabled) {
                selectVisibleCue(subtitle, ui.positionMs, ui.liveTranscribing)
            } else null

            if (ui.subtitlesEnabled && !ui.sidebarVisible) {
                SubtitleOverlay(
                    cue = cue,
                    translated = cue?.let { subtitle.translations[it.index] },
                    showOriginal = settings.bilingual || !ui.translationEnabled,
                    showTranslation = ui.translationEnabled,
                    fontSizeSp = settings.fontSizeSp,
                    bottomPadding = if (ui.controlsVisible) 190.dp else 28.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(end = if (ui.sidebarVisible) drawerWidth else 0.dp),
                )
            }

            Osc(
                visible = ui.controlsVisible,
                isPlaying = ui.isPlaying,
                positionMs = ui.positionMs,
                durationMs = ui.durationMs,
                bufferedMs = ui.bufferedMs,
                speed = ui.playbackSpeed,
                subtitlesEnabled = ui.subtitlesEnabled,
                translationEnabled = ui.translationEnabled,
                liveTranscribing = ui.liveTranscribing,
                onToggleLiveTranscription = viewModel::toggleLiveTranscription,
                onTogglePlay = viewModel::togglePlay,
                onSeek = viewModel::seekTo,
                onSpeedClick = viewModel::cyclePlaybackSpeed,
                onToggleSubtitles = viewModel::toggleSubtitles,
                onToggleTranslation = viewModel::toggleTranslation,
                onOpenSidebar = viewModel::toggleSidebar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(end = if (ui.sidebarVisible) drawerWidth else 0.dp),
            )

            SidebarDrawer(
                visible = ui.sidebarVisible,
                subtitleState = subtitle,
                audioTracks = ui.audioTracks,
                positionMs = ui.positionMs,
                onSeek = viewModel::seekTo,
                onSelectTrack = viewModel::selectAudioTrack,
                onStartTranslation = viewModel::startTranslation,
                onLoadSubtitle = { subtitlePicker.launch(arrayOf("*/*")) },
                onOpenSettings = { viewModel.showSettings(true) },
                onToggleLiveTranscription = viewModel::toggleLiveTranscription,
                liveTranscribing = ui.liveTranscribing,
                offlineSubtitleLoaded = ui.offlineSubtitleLoaded,
                volumeGainPercent = settings.volumeGainPercent,
                onVolumeGainChange = { percent ->
                    viewModel.updateSettings { it.copy(volumeGainPercent = percent) }
                },
                onStartPreprocess = {
                    viewModel.startPreprocess()
                    viewModel.toggleSidebar()
                },
                drawerWidth = drawerWidth,
                fullScreen = drawerFullScreen,
                onExportSubtitle = {
                    if (subtitle.cues.isEmpty()) {
                        viewModel.showMessage("暂无可导出的字幕")
                    } else {
                        subtitleExporter.launch("${ui.title.substringBeforeLast('.')}-translated.srt")
                    }
                },
                onDismiss = viewModel::toggleSidebar,
                onCloseVideo = viewModel::closeVideo,
            )

            PreprocessCard(
                state = preprocess,
                onCancel = viewModel::cancelPreprocess,
                onDismiss = viewModel::dismissPreprocess,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
            )

            if (ui.settingsVisible) {
                SurfaceSettings(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun SurfaceSettings(viewModel: PlayerViewModel) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SettingsScreen(
            settings = viewModel.settings.collectAsStateWithLifecycle().value,
            onChange = viewModel::updateSettings,
            onClose = { viewModel.showSettings(false) },
        )
    }
}
