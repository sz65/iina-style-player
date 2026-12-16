package com.iinastyle.player

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iinastyle.player.player.PlayerScreen
import com.iinastyle.player.settings.SettingsScreen
import com.iinastyle.player.ui.theme.IinaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            IinaTheme {
                val ui by viewModel.ui.collectAsStateWithLifecycle()
                if (ui.videoUri == null) {
                    if (ui.settingsVisible) {
                        SettingsScreen(
                            settings = viewModel.settings.collectAsStateWithLifecycle().value,
                            onChange = viewModel::updateSettings,
                            onClose = { viewModel.showSettings(false) },
                        )
                    } else {
                        HomeScreen(
                            onOpenVideo = { uri -> viewModel.openVideo(uri) },
                            onOpenSettings = { viewModel.showSettings(true) },
                        )
                    }
                } else {
                    PlayerScreen(viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW) viewModel.openVideo(uri)
    }
}

@Composable
private fun HomeScreen(
    onOpenVideo: (android.net.Uri) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onOpenVideo) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("IINA Style", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "播放器 + 实时字幕翻译",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = { videoPicker.launch(arrayOf("video/*")) }) { Text("选择视频") }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onOpenSettings) { Text("翻译设置") }
        }
    }
}
