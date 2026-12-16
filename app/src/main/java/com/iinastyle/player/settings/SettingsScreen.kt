package com.iinastyle.player.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.iinastyle.player.data.TranslatorSettings

@Composable
fun SettingsScreen(
    settings: TranslatorSettings,
    onChange: ((TranslatorSettings) -> TranslatorSettings) -> Unit,
    onClose: () -> Unit,
) {
    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var model by remember(settings.model) { mutableStateOf(settings.model) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("翻译设置", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("完成") }
        }
        Text(
            "使用 OpenAI 兼容接口，DeepSeek、通义千问、Ollama 等均可直接填入。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("模型") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                onChange {
                    it.copy(baseUrl = baseUrl, apiKey = apiKey, model = model)
                }
            },
            enabled = baseUrl.isNotBlank() && model.isNotBlank(),
            modifier = Modifier.align(Alignment.End),
        ) { Text("保存连接信息") }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("目标语言", modifier = Modifier.weight(1f))
            LanguageSelector(
                selected = settings.targetLanguage,
                options = listOf("简体中文", "繁体中文", "英语", "日语", "韩语", "法语", "德语", "西班牙语"),
                onSelect = { lang -> onChange { it.copy(targetLanguage = lang) } },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("双语字幕", modifier = Modifier.weight(1f))
            Switch(checked = settings.bilingual, onCheckedChange = { on -> onChange { it.copy(bilingual = on) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("加载字幕后自动翻译", modifier = Modifier.weight(1f))
            Switch(checked = settings.autoTranslate, onCheckedChange = { on -> onChange { it.copy(autoTranslate = on) } })
        }
        Text("字幕字号 ${settings.fontSizeSp}sp")
        Slider(
            value = settings.fontSizeSp.toFloat(),
            onValueChange = { size -> onChange { it.copy(fontSizeSp = size.toInt()) } },
            valueRange = 12f..40f,
        )
        Text("翻译并发 ${settings.concurrency}")
        Slider(
            value = settings.concurrency.toFloat(),
            onValueChange = { value -> onChange { it.copy(concurrency = value.toInt()) } },
            valueRange = 1f..8f,
        )
    }
}

@Composable
private fun LanguageSelector(
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        TextButton(onClick = { expanded = true }) { Text(selected) }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}
