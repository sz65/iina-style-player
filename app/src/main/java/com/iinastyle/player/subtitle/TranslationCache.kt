package com.iinastyle.player.subtitle

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * 以「源文本 + 模型 + 目标语言」为键持久化翻译结果。
 * 重复打开同一部片子时命中缓存，避免再次消耗 API 额度。
 */
class TranslationCache(context: Context) {

    private val dir = File(context.filesDir, "translations").apply { mkdirs() }
    private val mutex = Mutex()
    private val memory = mutableMapOf<String, String>()

    suspend fun get(key: String): String? = mutex.withLock {
        memory[key] ?: readDisk(key)?.also { memory[key] = it }
    }

    suspend fun put(key: String, value: String) = mutex.withLock {
        memory[key] = value
        runCatching { File(dir, "${hash(key)}.txt").writeText(value) }
    }

    suspend fun getMany(keys: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (key in keys) get(key)?.let { result[key] = it }
        return result
    }

    private suspend fun readDisk(key: String): String? = withContext(Dispatchers.IO) {
        val file = File(dir, "${hash(key)}.txt")
        if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    companion object {
        fun key(text: String, model: String, targetLanguage: String): String =
            "$model|$targetLanguage|${text.trim()}"

        fun hash(raw: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
