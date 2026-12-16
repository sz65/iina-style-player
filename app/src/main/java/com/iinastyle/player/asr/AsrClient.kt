package com.iinastyle.player.asr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString

data class AsrSegment(val startMs: Long, val endMs: Long, val text: String)

/** 与服务端约定：客户端发送 16kHz mono PCM16 二进制帧，服务端返回文本 JSON 字幕段。 */
class AsrClient(
    private val client: OkHttpClient = OkHttpClient(),
) {
    interface Listener {
        fun onReady()
        fun onSegment(segment: AsrSegment)
        fun onError(message: String)
        fun onClosed()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private var webSocket: WebSocket? = null

    fun connect(baseUrl: String, listener: Listener) {
        close()
        val request = Request.Builder().url(webSocketUrl(baseUrl)).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = listener.onReady()

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj = json.parseToJsonElement(text).jsonObject
                    if (obj["type"]?.jsonPrimitive?.content == "error") {
                        listener.onError(obj["message"]?.jsonPrimitive?.content ?: "服务端识别错误")
                        null
                    } else {
                        AsrSegment(
                            startMs = obj["start_ms"]?.jsonPrimitive?.long
                                ?: (obj.getValue("start").jsonPrimitive.content.toDouble() * 1000).toLong(),
                            endMs = obj["end_ms"]?.jsonPrimitive?.long
                                ?: (obj.getValue("end").jsonPrimitive.content.toDouble() * 1000).toLong(),
                            text = obj.getValue("text").jsonPrimitive.content,
                        )
                    }
                }.onSuccess {
                    if (it != null && it.text.isNotBlank()) listener.onSegment(it)
                }.onFailure { listener.onError("识别结果解析失败: ${it.message}") }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                listener.onError("ASR 连接失败: ${t.message}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = listener.onClosed()
        })
    }

    fun sendPcm(pcm: ByteArray) {
        if (pcm.isNotEmpty()) webSocket?.send(pcm.toByteString())
    }

    fun close() {
        webSocket?.close(1000, "client stop")
        webSocket = null
    }

    companion object {
        fun webSocketUrl(baseUrl: String): String {
            val base = baseUrl.trim().trimEnd('/')
            val scheme = when {
                base.startsWith("https://") -> "wss://"
                base.startsWith("wss://") -> "wss://"
                base.startsWith("ws://") -> "ws://"
                else -> "ws://"
            }
            val withoutScheme = base.substringAfter("://")
            val host = withoutScheme.substringBefore('/')
            val path = if (withoutScheme.contains("/ws/asr")) {
                withoutScheme.substring(withoutScheme.indexOf("/ws/asr"))
            } else {
                "/ws/asr"
            }
            return "$scheme$host$path"
        }
    }
}
