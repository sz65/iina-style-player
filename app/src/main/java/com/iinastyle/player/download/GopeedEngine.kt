package com.iinastyle.player.download

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

data class BtRuntimeStatus(
    val status: String,
    val downloaded: Long,
    val total: Long,
    val speed: Long,
)

/** Gopeed 内嵌引擎只监听本机回环地址，不对外开放端口。 */
class GopeedEngine(private val context: Context) {
    private val startMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    @Volatile
    private var port = 0

    suspend fun ensureStarted(): Int = startMutex.withLock {
        if (port > 0) return@withLock port
        val downloadDir = File(context.filesDir, "gopeed-downloads").absolutePath
        val storageDir = File(context.filesDir, "gopeed").apply { mkdirs() }
        val config = buildJsonObject {
            put("network", "tcp")
            put("address", "127.0.0.1:0")
            put("apiEnable", true)
            put("refreshInterval", 500)
            put("storage", "bolt")
            put("storageDir", storageDir.absolutePath)
            put("tempDir", File(context.cacheDir, "gopeed").apply { mkdirs() }.absolutePath)
            putJsonArray("whiteDownloadDirs") { add(downloadDir) }
            putJsonObject("downloadConfig") {
                put("downloadDir", downloadDir)
                put("maxRunning", 3)
                put("autoStartTasks", true)
                put("autoDeleteMissingFileTasks", false)
            }
        }
        val started = callStaticNumber("start", config.toString())
        var resolvedPort = started
        if (resolvedPort <= 0) {
            val result = callStaticString("startAPIServer")
            resolvedPort = runCatching {
                json.parseToJsonElement(result).jsonObject["state"]!!.jsonObject["runningPort"]!!.jsonPrimitive.long.toInt()
            }.getOrDefault(0)
            if (resolvedPort <= 0) error("Gopeed API 服务启动失败: ${result.take(240)}")
        }
        if (resolvedPort <= 0) error("Gopeed 引擎启动失败")
        port = resolvedPort
        resolvedPort
    }

    suspend fun createTask(rawUrl: String, headers: Map<String, String> = emptyMap()): String {
        val body = buildJsonObject {
            putJsonObject("req") {
                put("rawUrl", rawUrl)
                put("url", rawUrl)
                if (headers.isNotEmpty()) {
                    putJsonObject("extra") {
                        putJsonObject("header") { headers.forEach { (key, value) -> put(key, value) } }
                    }
                }
            }
            putJsonObject("opts") {
                put("path", File(context.filesDir, "gopeed-downloads").absolutePath)
                put("skipAutoCategorize", true)
            }
        }
        val response = api("POST", "/api/v1/tasks", body.toString())
        val data = response["data"]
        return (data as? JsonPrimitive)?.content
            ?: (data as? JsonObject)?.get("id")?.jsonPrimitive?.content
            ?: error("Gopeed 创建任务响应异常: ${response.toString().take(300)}")
    }

    suspend fun status(engineTaskId: String): BtRuntimeStatus {
        val data = api("GET", "/api/v1/tasks/$engineTaskId/status").getValue("data").jsonObject
        return BtRuntimeStatus(
            status = data["status"]?.jsonPrimitive?.content ?: "ready",
            downloaded = data["downloaded"]?.jsonPrimitive?.long ?: 0,
            total = data["total"]?.jsonPrimitive?.long ?: 0,
            speed = data["speed"]?.jsonPrimitive?.long ?: 0,
        )
    }

    suspend fun pause(engineTaskId: String) {
        api("PUT", "/api/v1/tasks/$engineTaskId/pause")
    }

    suspend fun resume(engineTaskId: String) {
        api("PUT", "/api/v1/tasks/$engineTaskId/continue")
    }

    suspend fun delete(engineTaskId: String) {
        api("DELETE", "/api/v1/tasks/$engineTaskId?force=true")
    }

    /** BT 可能是多文件资源，选择最大的可用视频文件作为播放目标。 */
    suspend fun playableFile(engineTaskId: String): File? {
        val task = api("GET", "/api/v1/tasks/$engineTaskId").getValue("data").jsonObject
        val meta = task["meta"]?.jsonObject ?: return null
        val baseDir = meta["opts"]?.jsonObject?.get("path")?.jsonPrimitive?.content.orEmpty()
        val resource = meta["res"]?.jsonObject ?: return null
        val resourceName = resource["name"]?.jsonPrimitive?.content.orEmpty()
        val files = resource["files"]?.let { it as? kotlinx.serialization.json.JsonArray } ?: return null
        val candidates = files.mapNotNull { item ->
            val file = item as? JsonObject ?: return@mapNotNull null
            val path = file["path"]?.jsonPrimitive?.content.orEmpty()
            val name = file["name"]?.jsonPrimitive?.content.orEmpty()
            val size = file["size"]?.jsonPrimitive?.long ?: 0
            if (!isVideoName(path.ifBlank { name })) return@mapNotNull null
            val candidates = buildList {
                if (File(path).isAbsolute) add(File(path))
                if (baseDir.isNotBlank()) {
                    add(File(baseDir, path.ifBlank { name }))
                    if (resourceName.isNotBlank()) add(File(File(baseDir, resourceName), path.ifBlank { name }))
                    add(File(baseDir, name))
                }
            }
            candidates.firstOrNull { it.exists() } ?: candidates.firstOrNull()
        }
        return candidates.filter { it.exists() }.maxByOrNull { it.length() } ?: candidates.firstOrNull()
    }

    private suspend fun api(method: String, path: String, body: String? = null): JsonObject = withContext(Dispatchers.IO) {
        val base = "http://127.0.0.1:${ensureStarted()}"
        val request = Request.Builder().url("$base$path").method(
            method,
            body?.toRequestBody("application/json".toMediaType()) ?: if (method == "PUT") "".toRequestBody() else null,
        ).build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("Gopeed HTTP ${response.code}: ${text.take(200)}")
            val root = json.parseToJsonElement(text).jsonObject
            if (root["code"]?.jsonPrimitive?.long != 0L) error(root["msg"]?.jsonPrimitive?.content ?: "Gopeed 请求失败")
            root
        }
    }

    suspend fun convertToMp4(input: File, output: File) = withContext(Dispatchers.IO) {
        runCatching {
            engineClass().getMethod("convertToMP4", String::class.java, String::class.java)
                .invoke(null, input.absolutePath, output.absolutePath)
        }.onFailure { error ->
            val cause = if (error is java.lang.reflect.InvocationTargetException) error.targetException else error
            throw IllegalStateException("MP4 转封装失败: ${cause.message}", cause)
        }
        Unit
    }

    private fun engineClass(): Class<*> = Class.forName("libgopeed.Libgopeed")

    private fun callStaticNumber(name: String, argument: String): Int = runCatching {
        engineClass().getMethod(name, String::class.java).invoke(null, argument) as Number
    }.getOrElse { throw IllegalStateException("Gopeed Android AAR 未打包或接口不兼容", it) }.toInt()

    private fun callStaticString(name: String): String = runCatching {
        engineClass().getMethod(name).invoke(null) as String
    }.getOrElse { throw IllegalStateException("无法启动 Gopeed API 服务", it) }

    private fun isVideoName(name: String): Boolean {
        val extension = name.substringAfterLast('.', "").lowercase()
        return extension in setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "mpg", "mpeg", "flv", "ts", "m2ts")
    }
}
