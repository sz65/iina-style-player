package com.iinastyle.player.sniff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSizeProbeTest {
    @Test
    fun `content range total wins over chunk length`() {
        assertEquals(1048576L, MediaSizeProbe.parseTotalSize(1, "bytes 0-0/1048576"))
        assertEquals(900L, MediaSizeProbe.parseTotalSize(900, null))
        assertNull(MediaSizeProbe.parseTotalSize(-1, null))
        assertNull(MediaSizeProbe.parseTotalSize(0, null))
    }
}
