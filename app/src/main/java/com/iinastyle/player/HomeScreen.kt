package com.iinastyle.player

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iinastyle.player.ui.glass.AmbientBackground
import com.iinastyle.player.ui.glass.GlassCard
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaDeepGreen
import com.iinastyle.player.ui.theme.IinaDivider
import com.iinastyle.player.ui.theme.IinaOnSurface

@Composable
fun HomeScreen(
    onOpenVideo: (Uri) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onOpenVideo) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = androidx.compose.ui.graphics.Color.Transparent,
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
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "播放器",
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "设置", tint = IinaAccent)
                }
            }
            Text(
                "IINA STYLE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(28.dp))

            GlassCard(
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
                elevation = 26.dp,
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(R.drawable.app_icon),
                        contentDescription = null,
                        modifier = Modifier
                            .size(92.dp)
                            .shadow(
                                24.dp,
                                RoundedCornerShape(22.dp),
                                ambientColor = IinaAccent.copy(alpha = 0.22f),
                                spotColor = IinaAccent.copy(alpha = 0.28f),
                            )
                            .clip(RoundedCornerShape(22.dp)),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text("原声沉浸，字幕随行", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "本地视频播放、语音识别与双语翻译，\n都在一个干净的播放界面里完成。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = { videoPicker.launch(arrayOf("video/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .shadow(
                                16.dp,
                                RoundedCornerShape(14.dp),
                                ambientColor = IinaAccent.copy(alpha = 0.18f),
                                spotColor = IinaAccent.copy(alpha = 0.3f),
                            ),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IinaAccent,
                            contentColor = IinaDeepGreen,
                        ),
                    ) { Text("打开视频", fontWeight = FontWeight.SemiBold) }
                }
            }

            SectionLabel("能力")
            GlassCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    FeatureRow(Icons.Default.ClosedCaption, "外挂字幕", "SRT / WebVTT，自动处理常见编码")
                    FeatureDivider()
                    FeatureRow(Icons.Default.RecordVoiceOver, "语音转写", "云端大模型识别，无需本地运行模型")
                    FeatureDivider()
                    FeatureRow(Icons.Default.Translate, "实时翻译", "双语字幕与翻译缓存，按需启停")
                    FeatureDivider()
                    FeatureRow(Icons.Default.Save, "离线字幕包", "同一视频再次打开无需重复调用接口")
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "为安静观影而设计",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(28.dp))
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
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(color = IinaDeepGreen, shape = RoundedCornerShape(10.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = IinaAccent,
                modifier = Modifier.padding(8.dp).size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FeatureDivider() {
    HorizontalDivider(color = IinaDivider.copy(alpha = 0.65f), thickness = 0.5.dp)
}
