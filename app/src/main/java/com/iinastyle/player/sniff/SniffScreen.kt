package com.iinastyle.player.sniff

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iinastyle.player.download.DownloadNames
import com.iinastyle.player.ui.glass.AmbientBackground
import com.iinastyle.player.ui.glass.GlassCard
import com.iinastyle.player.ui.theme.IinaAccent
import com.iinastyle.player.ui.theme.IinaOnSurface
import com.iinastyle.player.ui.theme.IinaSuccess
import kotlinx.coroutines.launch

@Composable
fun SniffScreen(
    initialUrl: String,
    onClose: () -> Unit,
    onDownload: (SniffedMedia, Map<String, String>) -> Unit,
) {
    val controller = remember { MediaSniffController() }
    val results by controller.results.collectAsStateWithLifecycle()
    var webView by remember { mutableStateOf<WebView?>(null) }
    val scope = rememberCoroutineScope()
    val sizeProbe = remember { MediaSizeProbe() }

    LaunchedEffect(results) {
        results.filter {
            it.sizeBytes == null && !it.sizeLoading && it.kind != SniffKind.HLS && it.kind != SniffKind.DASH
        }.forEach { media ->
            controller.markSizeLoading(media.url, true)
            scope.launch {
                val size = sizeProbe.probe(media.url, controller.headersFor(media))
                controller.updateSize(media.url, size)
            }
        }
    }

    BackHandler {
        val current = webView
        if (current?.canGoBack() == true) current.goBack() else onClose()
    }
    DisposableEffect(Unit) {
        onDispose { webView?.destroy() }
    }

    Surface(color = Color.Transparent, contentColor = IinaOnSurface, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackground()
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = IinaAccent)
                    }
                    Column {
                        Text("网页嗅探", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "公开且有权保存的内容 · 不支持 DRM 绕过",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                GlassCard(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), elevation = 10.dp) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayCircleOutline, contentDescription = null, tint = IinaSuccess)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "在页面中播放视频，媒体地址出现后选择下载。",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${results.size}", color = IinaAccent, style = MaterialTheme.typography.titleMedium)
                    }
                }
                AndroidView(
                    factory = { context ->
                        createSniffWebView(context, initialUrl, controller).also { webView = it }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp)),
                )
                if (results.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(results, key = { it.url }) { media ->
                            GlassCard(modifier = Modifier.fillMaxWidth(), elevation = 8.dp) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            media.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Text(
                                            "${media.kind.name} · ${if (media.source == SniffSource.DOM) "页面视频" else "网络请求"} · ${mediaSizeLabel(media)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = { onDownload(media, controller.headersFor(media)) }) {
                                        Icon(Icons.Default.Download, contentDescription = null, tint = IinaAccent)
                                        Spacer(Modifier.width(4.dp))
                                        Text("下载", color = IinaAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSniffWebView(
    context: android.content.Context,
    initialUrl: String,
    controller: MediaSniffController,
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    webChromeClient = WebChromeClient()
    val bridge = object {
        @JavascriptInterface
        fun onMedia(source: String) {
            MediaUrlDetector.fromDom(source, controller.currentPageUrl)?.let(controller::offer)
        }
    }
    addJavascriptInterface(bridge, "IinaSniffer")
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
            if (url != null) controller.onPageStarted(url)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            if (view == null || url == null) return
            controller.onPageFinished(url, view.title, view.settings.userAgentString)
            view.evaluateJavascript(DOM_SNIFF_SCRIPT, null)
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val url = request?.url?.toString() ?: return null
            MediaUrlDetector.fromNetwork(url, controller.currentPageUrl)?.let(controller::offer)
            return null // 只观察，不替换网页响应
        }
    }
    loadUrl(initialUrl)
}

private fun mediaSizeLabel(media: SniffedMedia): String = when {
    media.sizeLoading -> "读取大小…"
    media.sizeBytes != null && media.sizeBytes > 0 -> DownloadNames.formatBytes(media.sizeBytes)
    media.kind == SniffKind.HLS || media.kind == SniffKind.DASH -> "分片资源 · 下载时计算总大小"
    else -> "大小未知"
}

private val DOM_SNIFF_SCRIPT = """
    (() => {
      const emit = source => {
        if (source && !source.startsWith('blob:') && !source.startsWith('data:')) {
          IinaSniffer.onMedia(source);
        }
      };
      const scan = () => document.querySelectorAll('video, video source, audio source').forEach(node => {
        emit(node.currentSrc || node.src || node.getAttribute('src'));
      });
      scan();
      new MutationObserver(scan).observe(document.documentElement, {
        childList: true, subtree: true, attributes: true, attributeFilter: ['src']
      });
      document.querySelectorAll('video').forEach(video => {
        video.addEventListener('play', () => emit(video.currentSrc), { passive: true });
      });
    })();
""".trimIndent()
