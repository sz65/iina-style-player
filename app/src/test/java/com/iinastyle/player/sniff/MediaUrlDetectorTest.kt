package com.iinastyle.player.sniff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaUrlDetectorTest {

    @Test
    fun `detects playable network media but ignores ts segments`() {
        val page = "https://site.example/watch/123"
        assertEquals(SniffKind.HLS, MediaUrlDetector.fromNetwork("https://cdn.example/v/index.m3u8", page)?.kind)
        assertEquals(SniffKind.MP4, MediaUrlDetector.fromNetwork("https://cdn.example/v/movie.mp4?sign=1", page)?.kind)
        assertNull(MediaUrlDetector.fromNetwork("https://cdn.example/v/00001.ts", page))
        assertNull(MediaUrlDetector.fromNetwork("https://cdn.example/ad.js", page))
    }

    @Test
    fun `dom sources accept relative urls and reject blob`() {
        val media = MediaUrlDetector.fromDom("/media/video.mp4", "https://site.example/watch/1")
        assertEquals("https://site.example/media/video.mp4", media?.url)
        assertEquals(SniffSource.DOM, media?.source)
        assertTrue(MediaUrlDetector.isBlobOrData("blob:https://site.example/id"))
        assertNull(MediaUrlDetector.fromDom("blob:https://site.example/id", "https://site.example"))
    }

    @Test
    fun `signed google video url is recognized by mime query`() {
        val media = MediaUrlDetector.fromNetwork(
            "https://rr.googlevideo.com/videoplayback?mime=video%2Fmp4&signature=abc",
            "https://www.youtube.com/watch?v=1",
        )
        assertEquals(SniffKind.VIDEO, media?.kind)
        assertTrue(media?.url?.contains("signature=abc") == true)
    }
}
