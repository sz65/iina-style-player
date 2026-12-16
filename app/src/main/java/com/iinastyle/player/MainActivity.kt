package com.iinastyle.player

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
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
