package com.iinastyle.player.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleTranslatorTest {

    private val translator = SubtitleTranslator()

    @Test
    fun `endpoint appends v1 when missing`() {
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            SubtitleTranslator.endpoint("https://api.deepseek.com/"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            SubtitleTranslator.endpoint("https://api.openai.com/v1"),
        )
        assertEquals(
            "http://127.0.0.1:8000/chat/completions",
            SubtitleTranslator.endpoint("http://127.0.0.1:8000/chat/completions"),
        )
    }

    @Test
    fun `parse json array response`() {
        val source = listOf("Hello", "World")
        val result = translator.parseTranslatedLines("""["你好","世界"]""", source)
        assertEquals(listOf("你好", "世界"), result)
    }

    @Test
    fun `parse markdown fenced response`() {
        val source = listOf("Hello")
        val result = translator.parseTranslatedLines("```json\n[\"你好\"]\n```", source)
        assertEquals(listOf("你好"), result)
    }

    @Test
    fun `blank translation falls back to source`() {
        val source = listOf("Hello")
        assertEquals(source, translator.parseTranslatedLines("""[""]""", source))
    }

    @Test(expected = TranslationException::class)
    fun `mismatched count is rejected`() {
        translator.parseTranslatedLines("""["只返回一条"]""", listOf("a", "b"))
    }

    @Test
    fun `cache key distinguishes model and language`() {
        val a = TranslationCache.key("hello", "m1", "简体中文")
        val b = TranslationCache.key("hello", "m2", "简体中文")
        val c = TranslationCache.key("hello", "m1", "英语")
        assertTrue(a != b && a != c)
        assertEquals(a, TranslationCache.key(" hello ", "m1", "简体中文"))
    }
}
