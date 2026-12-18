package com.iinastyle.player.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * 翻译走 OpenAI 兼容协议（DeepSeek、通义、Ollama 等同一套接口），
 * 因此这里只保存 baseUrl/apiKey/model 三元组，不为每家做独立实现。
 */
data class TranslatorSettings(
    val baseUrl: String = "https://api.deepseek.com",
    val apiKey: String = "",
    val model: String = "deepseek-chat",
    val targetLanguage: String = "简体中文",
    val sourceLanguage: String = "自动检测",
    val bilingual: Boolean = true,
    val autoTranslate: Boolean = true,
    val concurrency: Int = 3,
    val asrConcurrency: Int = 4,
    val batchSize: Int = 10,
    val fontSizeSp: Int = 20,
    val volumeGainPercent: Int = 100,
    val asrBaseUrl: String = "https://api.deepseek.com/v1/tools/asr",
    val asrApiKey: String = "",
    val asrModel: String = "",
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val baseUrl = stringPreferencesKey("translator_base_url")
        val apiKey = stringPreferencesKey("translator_api_key")
        val model = stringPreferencesKey("translator_model")
        val targetLanguage = stringPreferencesKey("target_language")
        val sourceLanguage = stringPreferencesKey("source_language")
        val bilingual = booleanPreferencesKey("bilingual")
        val autoTranslate = booleanPreferencesKey("auto_translate")
        val concurrency = intPreferencesKey("translate_concurrency")
        val asrConcurrency = intPreferencesKey("asr_concurrency")
        val batchSize = intPreferencesKey("translate_batch_size")
        val fontSizeSp = intPreferencesKey("subtitle_font_size")
        val volumeGainPercent = intPreferencesKey("volume_gain_percent")
        val asrBaseUrl = stringPreferencesKey("asr_base_url")
        val asrApiKey = stringPreferencesKey("asr_api_key")
        val asrModel = stringPreferencesKey("asr_model")
    }

    val settings: Flow<TranslatorSettings> = context.dataStore.data.map { p ->
        TranslatorSettings(
            baseUrl = p[Keys.baseUrl] ?: "https://api.deepseek.com",
            apiKey = p[Keys.apiKey] ?: "",
            model = p[Keys.model] ?: "deepseek-chat",
            targetLanguage = p[Keys.targetLanguage] ?: "简体中文",
            sourceLanguage = p[Keys.sourceLanguage] ?: "自动检测",
            bilingual = p[Keys.bilingual] ?: true,
            autoTranslate = p[Keys.autoTranslate] ?: true,
            concurrency = (p[Keys.concurrency] ?: 3).coerceIn(1, 8),
            asrConcurrency = (p[Keys.asrConcurrency] ?: 4).coerceIn(1, 8),
            batchSize = (p[Keys.batchSize] ?: 10).coerceIn(1, 30),
            fontSizeSp = (p[Keys.fontSizeSp] ?: 20).coerceIn(12, 40),
            volumeGainPercent = (p[Keys.volumeGainPercent] ?: 100).coerceIn(100, 300),
            asrBaseUrl = p[Keys.asrBaseUrl] ?: "https://api.deepseek.com/v1/tools/asr",
            asrApiKey = p[Keys.asrApiKey] ?: "",
            asrModel = p[Keys.asrModel] ?: "",
        )
    }

    suspend fun update(transform: (TranslatorSettings) -> TranslatorSettings) {
        val updated = transform(settings.first())
        context.dataStore.edit { p ->
            p[Keys.baseUrl] = updated.baseUrl.trim().trimEnd('/')
            p[Keys.apiKey] = updated.apiKey.trim()
            p[Keys.model] = updated.model.trim()
            p[Keys.targetLanguage] = updated.targetLanguage
            p[Keys.sourceLanguage] = updated.sourceLanguage
            p[Keys.bilingual] = updated.bilingual
            p[Keys.autoTranslate] = updated.autoTranslate
            p[Keys.concurrency] = updated.concurrency.coerceIn(1, 8)
            p[Keys.asrConcurrency] = updated.asrConcurrency.coerceIn(1, 8)
            p[Keys.batchSize] = updated.batchSize.coerceIn(1, 30)
            p[Keys.fontSizeSp] = updated.fontSizeSp.coerceIn(12, 40)
            p[Keys.volumeGainPercent] = updated.volumeGainPercent.coerceIn(100, 300)
            p[Keys.asrBaseUrl] = updated.asrBaseUrl.trim().trimEnd('/')
            p[Keys.asrApiKey] = updated.asrApiKey.trim()
            p[Keys.asrModel] = updated.asrModel.trim()
        }
    }
}
