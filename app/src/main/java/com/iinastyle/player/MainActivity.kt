package com.iinastyle.player

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iinastyle.player.download.DownloadViewModel
import com.iinastyle.player.download.DownloadsScreen
import com.iinastyle.player.player.PlayerScreen
import com.iinastyle.player.settings.SettingsScreen
import com.iinastyle.player.sniff.SniffScreen
import com.iinastyle.player.storage.StorageScreen
import com.iinastyle.player.storage.StorageViewModel
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaDeepGreen
import com.iinastyle.player.ui.theme.IinaOnSurfaceMuted
import com.iinastyle.player.ui.theme.IinaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()
    private val downloadViewModel: DownloadViewModel by viewModels()
    private val storageViewModel: StorageViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            IinaTheme {
                val ui by viewModel.ui.collectAsStateWithLifecycle()
                var sniffUrl by rememberSaveable { mutableStateOf<String?>(null) }
                if (ui.videoUri != null) {
                    PlayerScreen(viewModel)
                } else {
                    var section by rememberSaveable { mutableIntStateOf(0) }
                    val activeSniffUrl = sniffUrl
                    if (activeSniffUrl != null) {
                        SniffScreen(
                            initialUrl = activeSniffUrl,
                            onClose = { sniffUrl = null },
                            onDownload = { media, headers ->
                                val error = downloadViewModel.add(media.url, headers)
                                if (error == null) {
                                    sniffUrl = null
                                    section = 1
                                }
                            },
                        )
                    } else {
                        Scaffold(
                            containerColor = Color.Transparent,
                            bottomBar = {
                                NavigationBar(
                                    containerColor = Color(0xF2111815),
                                    tonalElevation = 0.dp,
                                ) {
                                    AppTab.entries.forEach { tab ->
                                        NavigationBarItem(
                                            selected = section == tab.ordinal,
                                            onClick = { section = tab.ordinal },
                                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                                            label = { Text(tab.label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = IinaAccent,
                                                selectedTextColor = IinaAccent,
                                                indicatorColor = IinaDeepGreen,
                                                unselectedIconColor = IinaOnSurfaceMuted,
                                                unselectedTextColor = IinaOnSurfaceMuted,
                                            ),
                                        )
                                    }
                                }
                            },
                        ) { padding ->
                            Box(modifier = Modifier.padding(padding)) {
                                when (section) {
                                    0 -> HomeScreen(
                                        onOpenVideo = { uri -> viewModel.openVideo(uri) },
                                        onOpenSettings = { section = 3 },
                                    )
                                    1 -> DownloadsScreen(
                                        viewModel = downloadViewModel,
                                        onPlay = { task ->
                                            downloadViewModel.play(task) { uri, title -> viewModel.openVideo(uri, title) }
                                        },
                                        onSniff = { url -> sniffUrl = url },
                                    )
                                    2 -> StorageScreen(
                                        storageViewModel = storageViewModel,
                                        downloadViewModel = downloadViewModel,
                                        onDeleteTask = { task ->
                                            downloadViewModel.delete(task).join()
                                            storageViewModel.refresh()
                                        },
                                    )
                                    else -> SettingsScreen(
                                        settings = viewModel.settings.collectAsStateWithLifecycle().value,
                                        onChange = viewModel::updateSettings,
                                        onClose = { section = 0 },
                                    )
                                }
                            }
                        }
                    }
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

private enum class AppTab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    HOME("播放", Icons.Default.Home),
    DOWNLOADS("下载", Icons.Default.Download),
    STORAGE("存储", Icons.Default.Storage),
    SETTINGS("设置", Icons.Default.Settings),
}
