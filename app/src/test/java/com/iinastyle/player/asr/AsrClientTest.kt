package com.iinastyle.player.asr

import org.junit.Assert.assertEquals
import org.junit.Test

class AsrClientTest {

    @Test
    fun `http server url becomes websocket endpoint`() {
        assertEquals(
            "ws://192.168.1.10:8000/ws/asr",
            AsrClient.webSocketUrl("http://192.168.1.10:8000"),
        )
        assertEquals(
            "wss://asr.example.com/ws/asr",
            AsrClient.webSocketUrl("https://asr.example.com/"),
        )
    }

    @Test
    fun `explicit websocket path is preserved`() {
        assertEquals("ws://127.0.0.1:8000/ws/asr", AsrClient.webSocketUrl("ws://127.0.0.1:8000/ws/asr"))
    }
}
