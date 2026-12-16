package com.iinastyle.player.asr

import com.iinastyle.player.data.TranslatorSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class CloudAsrException(message: String) : IOException(message)

/** 云端 ASR：OpenAI 兼容的 POST /v1/audio/transcriptions，不在设备上运行任何模型。 */
class CloudAsrClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun transcribe(pcm: ByteArray, settings: TranslatorSettings): String = withContext(Dispatchers.IO) {
        val effectiveKey = settings.asrApiKey.ifBlank { settings.apiKey }
        if (effectiveKey.isBlank()) throw CloudAsrException("请先在设置中填写 DeepSeek 或 ASR API Key")
        val wav = WavEncoder.wrapPcm16(pcm)
        val bodyBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
        // DeepSeek /v1/tools/asr 不需要 model；OpenAI 兼容服务按需携带。
        if (settings.asrModel.isNotBlank()) {
            bodyBuilder.addFormDataPart("model", settings.asrModel)
        }
        val body = bodyBuilder
            .addFormDataPart("response_format", "json")
            .addFormDataPart(
                "file",
                "chunk.wav",
                wav.toRequestBody("audio/wav".toMediaType()),
            )
            .build()
        val request = Request.Builder()
            .url(endpoint(settings.asrBaseUrl))
            .addHeader("Authorization", "Bearer $effectiveKey")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw CloudAsrException("语音识别 ${response.code}: ${responseBody.take(300)}")
            }
            runCatching {
                val root = json.parseToJsonElement(responseBody).jsonObject
                root["text"]?.jsonPrimitive?.content
                    ?: root["data"]?.jsonObject?.get("text")?.jsonPrimitive?.content
                    ?: root["result"]?.jsonPrimitive?.content
                    ?: throw CloudAsrException("响应中没有转写文本")
            }.getOrElse { throw CloudAsrException("无法解析识别响应: ${responseBody.take(200)}") }
        }
    }

    companion object {
        fun endpoint(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            return when {
                base.endsWith("/audio/transcriptions") || base.endsWith("/tools/asr") -> base
                base.endsWith("/v1") -> "$base/audio/transcriptions"
                else -> "$base/v1/audio/transcriptions"
            }
        }
    }
}
