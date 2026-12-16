package com.iinastyle.player.subtitle

import kotlinx.serialization.Serializable

@Serializable
data class SubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translated: String? = null,
) {
    fun contains(positionMs: Long): Boolean = positionMs in startMs until endMs
}
