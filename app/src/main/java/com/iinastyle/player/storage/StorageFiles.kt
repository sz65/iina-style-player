package com.iinastyle.player.storage

import java.io.File

data class StorageUsage(
    val videosBytes: Long = 0,
    val subtitleBytes: Long = 0,
    val translationBytes: Long = 0,
    val engineBytes: Long = 0,
    val temporaryBytes: Long = 0,
) {
    val totalBytes: Long get() = videosBytes + subtitleBytes + translationBytes + engineBytes + temporaryBytes
}

object StorageFiles {
    fun bytesOf(root: File): Long {
        if (!root.exists()) return 0L
        return root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** 只删除目录内容，保留根目录，避免后续写入路径失效。 */
    fun clearContents(root: File): Int {
        if (!root.exists()) return 0
        var deleted = 0
        root.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                if (child.deleteRecursively()) deleted++
            } else if (child.delete()) {
                deleted++
            }
        }
        return deleted
    }
}
