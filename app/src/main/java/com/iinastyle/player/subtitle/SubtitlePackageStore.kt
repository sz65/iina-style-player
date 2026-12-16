package com.iinastyle.player.subtitle

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream

class SubtitlePackageStore(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, "subtitle_packages").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    suspend fun load(videoKey: String): SubtitlePackage? = mutex.withLock {
        val file = packageFile(videoKey)
        if (!file.exists()) return@withLock null
        runCatching { json.decodeFromString(SubtitlePackage.serializer(), file.readText()) }.getOrNull()
    }

    suspend fun save(value: SubtitlePackage) = mutex.withLock {
        runCatching {
            val file = packageFile(value.videoKey)
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(json.encodeToString(SubtitlePackage.serializer(), value))
            if (!temp.renameTo(file)) temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    /** SAF Uri 不作为身份依据；读取首尾各 1 MiB 计算内容指纹。 */
    suspend fun videoKey(uri: Uri): String = withContext(Dispatchers.IO) {
        val size = querySize(uri)
        runCatching {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                // 由 ParcelFileDescriptor 统一关闭，避免 FileInputStream 与 descriptor 重复 close。
                val channel = FileInputStream(descriptor.fileDescriptor).channel
                val actualSize = channel.size().takeIf { it > 0 } ?: size
                val sampleSize = minOf(actualSize, SAMPLE_BYTES.toLong()).toInt()
                val first = ByteArray(sampleSize)
                channel.position(0)
                readFully(channel, first)
                val last = if (actualSize > sampleSize) {
                    ByteArray(sampleSize).also {
                        channel.position(actualSize - sampleSize)
                        readFully(channel, it)
                    }
                } else ByteArray(0)
                return@withContext VideoKeyHasher.digest(actualSize, first, last)
            }
        }
        // 流式或受限 Uri 无法 seek 时，退化为元数据身份，不阻断播放。
        val name = queryName(uri)
        VideoKeyHasher.digest(size, "fallback:$name".toByteArray(), uri.toString().toByteArray())
    }

    private fun querySize(uri: Uri): Long {
        if (uri.scheme == "file") return File(uri.path ?: return 0).length()
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun queryName(uri: Uri): String = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    private fun readFully(channel: java.nio.channels.FileChannel, target: ByteArray) {
        val buffer = java.nio.ByteBuffer.wrap(target)
        while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
            // 文件读取可能不足一个缓冲区，循环直到末尾或读满。
        }
    }

    private fun packageFile(videoKey: String) = File(directory, "$videoKey.json")

    private companion object {
        const val SAMPLE_BYTES = 1024 * 1024
    }
}
