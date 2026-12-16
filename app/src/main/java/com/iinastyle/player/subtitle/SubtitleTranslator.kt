package com.iinastyle.player.subtitle

import com.iinastyle.player.data.TranslatorSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class TranslationException(message: String) : IOException(message)

/** OpenAI 兼容的批量字幕翻译，输入与输出严格保持同序同长。 */
class SubtitleTranslator(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translateBatch(
        texts: List<String>,
        settings: TranslatorSettings,
    ): List<String> = withContext(Dispatchers.IO) {
        require(texts.isNotEmpty()) { "texts must not be empty" }
        if (settings.apiKey.isBlank()) throw TranslationException("请先在设置中填写 API Key")

        val payload = buildJsonObject {
            put("model", settings.model)
            put("temperature", 0.2)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt(settings))
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray { texts.forEach { add(it) } }.toString())
                })
            }
        }

        val request = Request.Builder()
            .url(endpoint(settings.baseUrl))
            .addHeader("Authorization", "Bearer ${settings.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw TranslationException("翻译接口 ${response.code}: ${body.take(300)}")
            }
            val content = runCatching {
                json.parseToJsonElement(body).jsonObject["choices"]!!.jsonArray[0]
                    .jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
            }.getOrElse { throw TranslationException("无法解析接口响应: ${body.take(200)}") }
            parseTranslatedLines(content, texts)
        }
    }

    internal fun systemPrompt(settings: TranslatorSettings): String = """
        你是专业字幕翻译器。把用户给出的 JSON 字符串数组翻译为${settings.targetLanguage}。
        源语言：${settings.sourceLanguage}。
        要求：
        1. 只输出 JSON 数组，元素个数、顺序必须与输入完全一致，不要输出解释或 Markdown 代码块。
        2. 保留换行、专有名词、数字与时间信息；口语化但不要意译到丢失信息。
        3. 不要合并或拆分条目，不要为条目添加序号。
    """.trimIndent()

    internal fun parseTranslatedLines(content: String, source: List<String>): List<String> {
        val cleaned = content.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        val parsed = runCatching {
            json.parseToJsonElement(cleaned).jsonArray.map { it.jsonPrimitive.content }
        }.getOrElse {
            // 部分模型会输出带序号的纯文本，这里做降级解析，仍要求行数对齐。
            cleaned.lines().filter { it.isNotBlank() }
                .map { it.replace(Regex("^\\s*\\d+[.、)]\\s*"), "").trim().trim('"') }
        }
        if (parsed.size != source.size) {
            throw TranslationException("翻译返回 ${parsed.size} 条，预期 ${source.size} 条")
        }
        return parsed.mapIndexed { i, value -> value.ifBlank { source[i] } }
    }

    companion object {
        fun endpoint(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            return when {
                base.endsWith("/chat/completions") -> base
                base.endsWith("/v1") -> "$base/chat/completions"
                else -> "$base/v1/chat/completions"
            }
        }
    }
}
