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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import com.iinastyle.player.ui.theme.IinaDivider
import com.iinastyle.player.ui.theme.IinaSurface
import com.iinastyle.player.ui.theme.IinaSurfaceVariant

@Composable
fun SettingsScreen(
    settings: TranslatorSettings,
    onChange: ((TranslatorSettings) -> TranslatorSettings) -> Unit,
    onClose: () -> Unit,
) {
    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var model by remember(settings.model) { mutableStateOf(settings.model) }
    var asrBaseUrl by remember(settings.asrBaseUrl) { mutableStateOf(settings.asrBaseUrl) }
    var asrApiKey by remember(settings.asrApiKey) { mutableStateOf(settings.asrApiKey) }
    var asrModel by remember(settings.asrModel) { mutableStateOf(settings.asrModel) }

    // 必须用 Surface 提供 onSurface 作为 LocalContentColor。
    // 直接用 Box 时 Compose 默认前景是黑色，深色背景下标签会全部不可见。
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            SettingsTopBar(onClose)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SettingsSection("翻译服务", "兼容 OpenAI 协议，DeepSeek、通义千问、Ollama 均可使用") {
                    SettingsField("Base URL", baseUrl, { baseUrl = it })
                    SettingsField("API Key", apiKey, { apiKey = it }, isSecret = true)
                    SettingsField("模型", model, { model = it })
                    Button(
                        onClick = { onChange { it.copy(baseUrl = baseUrl, apiKey = apiKey, model = model) } },
                        enabled = baseUrl.isNotBlank() && model.isNotBlank(),
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("保存连接信息") }
                }

                SettingsSection("云端语音识别", "直接调用大模型转写接口，无需在电脑或手机上运行模型") {
                    SettingsField("ASR Base URL", asrBaseUrl, { asrBaseUrl = it })
                    SettingsField("ASR API Key", asrApiKey, { asrApiKey = it }, isSecret = true)
                    SettingsField("ASR 模型", asrModel, { asrModel = it })
                    Text(
                        "默认使用硅基流动 SenseVoiceSmall。也可填 Groq（https://api.groq.com/openai，模型 whisper-large-v3-turbo）或 OpenAI（模型 gpt-4o-mini-transcribe）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            onChange {
                                it.copy(asrBaseUrl = asrBaseUrl, asrApiKey = asrApiKey, asrModel = asrModel)
                            }
                        },
                        enabled = asrBaseUrl.isNotBlank() && asrModel.isNotBlank(),
                        modifier = Modifier.align(Alignment.End),
                    ) { Text("保存识别配置") }
                }

                SettingsSection("字幕") {
                    SettingsRow("目标语言") {
                        LanguageSelector(
                            selected = settings.targetLanguage,
                            options = listOf("简体中文", "繁体中文", "英语", "日语", "韩语", "法语", "德语", "西班牙语"),
                            onSelect = { lang -> onChange { it.copy(targetLanguage = lang) } },
                        )
                    }
                    SettingsDivider()
                    SettingsRow("双语字幕") {
                        Switch(checked = settings.bilingual, onCheckedChange = { on -> onChange { it.copy(bilingual = on) } })
                    }
                    SettingsDivider()
                    SettingsRow("加载字幕后自动翻译") {
                        Switch(checked = settings.autoTranslate, onCheckedChange = { on -> onChange { it.copy(autoTranslate = on) } })
                    }
                }

                SettingsSection("外观与性能") {
                    LabeledSlider(
                        title = "字幕字号",
                        valueText = "${settings.fontSizeSp} sp",
                        value = settings.fontSizeSp.toFloat(),
                        range = 12f..40f,
                        onValueChange = { size -> onChange { it.copy(fontSizeSp = size.toInt()) } },
                    )
                    LabeledSlider(
                        title = "翻译并发",
                        valueText = "${settings.concurrency}",
                        value = settings.concurrency.toFloat(),
                        range = 1f..8f,
                        onValueChange = { value -> onChange { it.copy(concurrency = value.toInt()) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTopBar(onClose: () -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "设置",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 12.dp).weight(1f),
            )
            TextButton(onClick = onClose) { Text("完成") }
        }
        HorizontalDivider(color = IinaDivider, thickness = 0.5.dp)
    }
}

@Composable
private fun SettingsSection(
    title: String,
    subtitle: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = IinaSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isSecret: Boolean = false,
    placeholder: String = "",
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = if (isSecret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = IinaSurfaceVariant,
            unfocusedContainerColor = IinaSurfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SettingsRow(title: String, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = IinaDivider.copy(alpha = 0.6f), thickness = 0.5.dp)
}

@Composable
private fun LabeledSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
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
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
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
