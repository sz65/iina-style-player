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
        if (settings.asrApiKey.isBlank()) throw CloudAsrException("请先在设置中填写 ASR API Key")
        val wav = WavEncoder.wrapPcm16(pcm)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", settings.asrModel)
            .addFormDataPart("response_format", "json")
            .addFormDataPart(
                "file",
                "chunk.wav",
                wav.toRequestBody("audio/wav".toMediaType()),
            )
            .build()
        val request = Request.Builder()
            .url(endpoint(settings.asrBaseUrl))
            .addHeader("Authorization", "Bearer ${settings.asrApiKey}")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw CloudAsrException("语音识别 ${response.code}: ${responseBody.take(300)}")
            }
            runCatching {
                json.parseToJsonElement(responseBody).jsonObject.getValue("text").jsonPrimitive.content
            }.getOrElse { throw CloudAsrException("无法解析识别响应: ${responseBody.take(200)}") }
        }
    }

    companion object {
        fun endpoint(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            return when {
                base.endsWith("/audio/transcriptions") -> base
                base.endsWith("/v1") -> "$base/audio/transcriptions"
                else -> "$base/v1/audio/transcriptions"
            }
        }
    }
}
