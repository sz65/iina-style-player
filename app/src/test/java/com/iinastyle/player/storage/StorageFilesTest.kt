package com.iinastyle.player.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `usage counts nested files only`() {
        val root = temp.newFolder("videos")
        File(root, "a.mp4").writeBytes(ByteArray(100))
        val nested = File(root, "season")
        nested.mkdirs()
        File(nested, "b.mp4").writeBytes(ByteArray(50))
        assertEquals(150L, StorageFiles.bytesOf(root))
        assertEquals(0L, StorageFiles.bytesOf(File(root, "missing")))
    }

    @Test
    fun `clear contents keeps root directory`() {
        val root = temp.newFolder("cache")
        File(root, "a.tmp").writeText("data")
        val nested = File(root, "segments")
        nested.mkdirs()
        File(nested, "b.tmp").writeText("data")
        StorageFiles.clearContents(root)
        assertTrue(root.exists())
        assertEquals(0L, StorageFiles.bytesOf(root))
        assertEquals(0, root.listFiles()?.size ?: 0)
    }
}
