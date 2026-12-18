package com.iinastyle.player.asr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.iinastyle.player.data.SettingsRepository
import com.iinastyle.player.data.TranslatorSettings
import com.iinastyle.player.subtitle.StoredSubtitleCue
import com.iinastyle.player.subtitle.SubtitlePackage
import com.iinastyle.player.subtitle.SubtitlePackageStore
import com.iinastyle.player.subtitle.SubtitleRepository
import com.iinastyle.player.subtitle.TimeRange
import com.iinastyle.player.subtitle.TranslationCache
import com.iinastyle.player.subtitle.merge
import com.iinastyle.player.subtitle.toSubtitleState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** 后台执行整部 ASR 与翻译；已保存的音频区间会在重启后跳过。 */
class PreprocessWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val uri = inputData.getString(KEY_URI) ?: return Result.failure(workDataOf("error" to "缺少视频地址"))
        val durationMs = inputData.getLong(KEY_DURATION_MS, 0L)
        val settings = SettingsRepository(applicationContext).settings.first()
        val packageStore = SubtitlePackageStore(applicationContext)
        val repository = SubtitleRepository(cache = TranslationCache(applicationContext))
        val manager = OfflineTranscriptionManager(
            context = applicationContext,
            onSegment = { segment ->
                repository.appendLiveCue(segment.startMs, segment.endMs, segment.text, sourceName = "整部离线字幕")
            },
            onProcessed = { range -> processedRanges = processedRanges.merge(range) },
            onCompleted = {},
        )
        var videoKey = ""
        return try {
            videoKey = packageStore.videoKey(android.net.Uri.parse(uri))
            val saved = packageStore.load(videoKey)
            processedRanges = saved?.processedRanges ?: emptyList()
            repository.updateSettings(settings)
            if (saved != null) {
                val savedState = saved.toSubtitleState()
                repository.load(savedState.cues, savedState.fileName, savedState.translations)
            }
            notifyProgress(0, durationMs, 0)
            manager.start(
                uri = android.net.Uri.parse(uri),
                durationMs = durationMs,
                settings = settings,
                existingRanges = processedRanges + (saved?.cues?.map { TimeRange(it.startMs, it.endMs) } ?: emptyList()),
            )
            var lastSavedAt = 0L
            while (true) {
                val current = manager.state.value
                setProgress(progress(current.audioPositionMs, durationMs, current.recognizedCount, current.processedChunks))
                when {
                    current.completed -> break
                    current.error != null -> throw IllegalStateException(current.error)
                    !current.running && !current.completed -> break
                }
                if (isStopped) return Result.success()
                val now = System.currentTimeMillis()
                if (now - lastSavedAt > 2000) {
                    savePackage(packageStore, videoKey, durationMs, settings, repository, processedRanges, false)
                    notifyProgress(current.audioPositionMs, durationMs, current.recognizedCount)
                    lastSavedAt = now
                }
                delay(500)
            }
            if (settings.apiKey.isNotBlank()) repository.startTranslation(0)
            while (repository.state.value.isTranslating) {
                val current = manager.state.value
                setProgress(progress(durationMs, durationMs, current.recognizedCount, current.processedChunks))
                delay(500)
            }
            savePackage(packageStore, videoKey, durationMs, settings, repository, processedRanges, true)
            Result.success(workDataOf("video_key" to videoKey))
        } catch (error: Exception) {
            runCatching {
                savePackage(packageStore, videoKey, durationMs, settings, repository, processedRanges, false)
            }
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure(workDataOf("error" to (error.message ?: "后台字幕转换失败")))
            }
        } finally {
            manager.close()
            repository.close()
        }
    }

    private var processedRanges: List<TimeRange> = emptyList()

    private suspend fun savePackage(
        store: SubtitlePackageStore,
        videoKey: String,
        durationMs: Long,
        settings: TranslatorSettings,
        repository: SubtitleRepository,
        ranges: List<TimeRange>,
        complete: Boolean,
    ) {
        if (videoKey.isBlank()) return
        val state = repository.state.value
        store.save(
            SubtitlePackage(
                videoKey = videoKey,
                durationMs = durationMs,
                targetLanguage = settings.targetLanguage,
                translationModel = settings.model,
                complete = complete,
                cues = state.cues.map {
                    StoredSubtitleCue(it.index, it.startMs, it.endMs, it.text, state.translations[it.index])
                },
                processedRanges = ranges,
            ),
        )
    }

    private fun notifyProgress(positionMs: Long, durationMs: Long, count: Int) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "后台字幕转换", NotificationManager.IMPORTANCE_LOW),
        )
        val percent = if (durationMs > 0) (positionMs * 100 / durationMs).toInt().coerceIn(0, 100) else 0
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("后台字幕转换")
            .setContentText("已识别 $count 段 · $percent% · 可离开应用")
            .setProgress(100, percent, durationMs <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { setForegroundAsync(ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)) }
    }

    private fun progress(positionMs: Long, durationMs: Long, recognized: Int, chunks: Int) = workDataOf(
        "audio_position_ms" to positionMs,
        "duration_ms" to durationMs,
        "recognized_count" to recognized,
        "processed_chunks" to chunks,
    )

    companion object {
        const val KEY_URI = "video_uri"
        const val KEY_DURATION_MS = "duration_ms"
        private const val CHANNEL_ID = "subtitle_preprocess"
        private const val NOTIFICATION_ID = 41001
    }
}
