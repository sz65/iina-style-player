package com.iinastyle.player.subtitle

import java.security.MessageDigest

object VideoKeyHasher {
    /** 只哈希首尾内容，大视频也能在毫秒级生成稳定指纹。 */
    fun digest(size: Long, first: ByteArray, last: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("iina-style-video-v1".toByteArray())
        digest.update(size.toString().toByteArray())
        digest.update(first)
        if (last.isNotEmpty()) digest.update(last)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
