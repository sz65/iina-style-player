package com.iinastyle.player.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadTaskTest {

    @Test
    fun `http and magnet links are accepted`() {
        assertTrue(DownloadNames.isSupportedUrl("https://example.com/video.mp4"))
        assertTrue(DownloadNames.isSupportedUrl("http://127.0.0.1:8080/video"))
        assertTrue(DownloadNames.isSupportedUrl("magnet:?xt=urn:btih:abc&dn=Demo%20Video.mp4"))
        assertFalse(DownloadNames.isSupportedUrl("magnet:?dn=missing-hash"))
        assertFalse(DownloadNames.isSupportedUrl("not a url"))
    }

    @Test
    fun `file name is sanitized and fallback is playable`() {
        assertEquals("movie.mp4", DownloadNames.fromUrl("https://example.com/a/movie.mp4?token=1"))
        assertEquals("bad_name.mp4", DownloadNames.fromUrl("https://example.com/bad:name.mp4"))
        assertTrue(DownloadNames.fromUrl("https://example.com/").endsWith(".mp4"))
        assertEquals(
            "Demo Video.mp4",
            DownloadNames.fromUrl("magnet:?xt=urn:btih:abc&dn=Demo%20Video.mp4"),
        )
    }

    @Test
    fun `m3u8 uses hls and output has mp4 extension`() {
        assertTrue(DownloadNames.isHlsUrl("https://example.com/vod/index.m3u8?token=1"))
        assertFalse(DownloadNames.isHlsUrl("https://example.com/video.mp4"))
        assertEquals("index.mp4", DownloadNames.mp4Name("index.m3u8"))
        assertEquals("merged.mp4", DownloadNames.mp4Name("merged.ts"))
    }

    @Test
    fun `content range determines total size`() {
        assertEquals(1000L, DownloadWorker.parseTotalBytes("bytes 100-999/1000", 900, 100))
        assertEquals(1000L, DownloadWorker.parseTotalBytes(null, 900, 100))
        assertEquals(0L, DownloadWorker.parseTotalBytes(null, -1, 100))
    }

    @Test
    fun `task progress and speed formatting`() {
        val task = DownloadTask("1", "https://example.com/a.mp4", "a.mp4", "/tmp/a", 2000, 500)
        assertEquals(0.25f, task.progress, 0.0001f)
        assertEquals("500 B", DownloadNames.formatBytes(500))
        assertEquals("1.0 MB", DownloadNames.formatBytes(1024 * 1024))
    }
}
