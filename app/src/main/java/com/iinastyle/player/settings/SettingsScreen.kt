package com.iinastyle.player.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.iinastyle.player.data.TranslatorSettings
import com.iinastyle.player.ui.glass.AmbientBackground
import com.iinastyle.player.ui.glass.GlassCard
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaDeepGreen
import com.iinastyle.player.ui.theme.IinaDivider
import com.iinastyle.player.ui.theme.IinaOnSurface
import com.iinastyle.player.ui.theme.IinaSuccess
import com.iinastyle.player.ui.theme.IinaSurfaceVariant
import kotlinx.coroutines.delay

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

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Transparent,
        contentColor = IinaOnSurface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackground()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "设置",
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClose) {
                    Text("完成", color = IinaAccent, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                "翻译、语音识别与播放外观",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionLabel("翻译服务")
            SettingsCard {
                Text(
                    "兼容 OpenAI 协议，DeepSeek、通义千问等可直接使用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IosTextField("Base URL", baseUrl, { baseUrl = it })
                IosTextField("API Key", apiKey, { apiKey = it }, isSecret = true)
                IosTextField("模型", model, { model = it })
                SaveButton(
                    text = "保存连接信息",
                    savedText = "连接信息已保存",
                    enabled = baseUrl.isNotBlank() && model.isNotBlank(),
                    onSave = { onChange { it.copy(baseUrl = baseUrl, apiKey = apiKey, model = model) } },
                )
            }

            SectionLabel("云端语音识别")
            SettingsCard {
                Text(
                    "默认使用 DeepSeek ASR；ASR Key 留空时复用上方翻译 Key。每块约 3 秒，符合接口 8 MiB / 120 秒限制。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IosTextField("ASR Base URL", asrBaseUrl, { asrBaseUrl = it })
                IosTextField("ASR API Key（留空复用翻译 Key）", asrApiKey, { asrApiKey = it }, isSecret = true)
                IosTextField("ASR 模型（DeepSeek 无需填写）", asrModel, { asrModel = it })
                SaveButton(
                    text = "保存识别配置",
                    savedText = "识别配置已保存",
                    enabled = asrBaseUrl.isNotBlank(),
                    onSave = {
                        onChange {
                            it.copy(asrBaseUrl = asrBaseUrl, asrApiKey = asrApiKey, asrModel = asrModel)
                        }
                    },
                )
            }

            SectionLabel("字幕")
            SettingsCard {
                SettingsRow("目标语言") {
                    LanguageSelector(
                        selected = settings.targetLanguage,
                        options = listOf("简体中文", "繁体中文", "英语", "日语", "韩语", "法语", "德语", "西班牙语"),
                        onSelect = { lang -> onChange { it.copy(targetLanguage = lang) } },
                    )
                }
                SettingsDivider()
                SettingsRow("双语字幕") {
                    IosSwitch(settings.bilingual) { on -> onChange { it.copy(bilingual = on) } }
                }
                SettingsDivider()
                SettingsRow("自动翻译") {
                    IosSwitch(settings.autoTranslate) { on -> onChange { it.copy(autoTranslate = on) } }
                }
            }

            SectionLabel("外观与性能")
            SettingsCard {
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
                LabeledSlider(
                    title = "整部识别并发",
                    valueText = "${settings.asrConcurrency}",
                    value = settings.asrConcurrency.toFloat(),
                    range = 1f..8f,
                    onValueChange = { value -> onChange { it.copy(asrConcurrency = value.toInt()) } },
                )
                Text(
                    "并发越高，整部字幕生成越快；遇到接口限流时请调低。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(32.dp))
        }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun IosTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    isSecret: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0x8026322D),
                unfocusedContainerColor = Color(0x66202A26),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = IinaAccent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 保存必须有可见结果：按钮立即变为勾选状态，2.4 秒后恢复。 */
@Composable
private fun SaveButton(
    text: String,
    savedText: String,
    enabled: Boolean,
    onSave: () -> Unit,
) {
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(saved) {
        if (saved) {
            delay(2400)
            saved = false
        }
    }
    Button(
        onClick = {
            onSave()
            saved = true
        },
        enabled = enabled && !saved,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .shadow(
                elevation = if (saved) 0.dp else 16.dp,
                shape = RoundedCornerShape(14.dp),
                ambientColor = IinaAccent.copy(alpha = 0.18f),
                spotColor = IinaAccent.copy(alpha = 0.28f),
            ),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (saved) IinaDeepGreen else IinaAccent,
            contentColor = if (saved) IinaSuccess else IinaDeepGreen,
            disabledContainerColor = if (saved) IinaDeepGreen else IinaSurfaceVariant,
            disabledContentColor = if (saved) IinaSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        if (saved) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(if (saved) savedText else text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsRow(title: String, trailing: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = IinaDivider.copy(alpha = 0.65f), thickness = 0.5.dp)
}

@Composable
private fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = IinaAccent,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = IinaSurfaceVariant,
            uncheckedBorderColor = IinaDivider,
        ),
    )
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
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = IinaAccent,
                activeTrackColor = IinaAccent,
                inactiveTrackColor = IinaSurfaceVariant,
            ),
        )
    }
}

@Composable
private fun LanguageSelector(selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        TextButton(onClick = { expanded = true }) { Text(selected, color = IinaAccent) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false })
            }
        }
    }
}
