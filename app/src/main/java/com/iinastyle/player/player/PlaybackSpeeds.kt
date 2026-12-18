package com.iinastyle.player.player

object PlaybackSpeeds {
    val playbackOptions = listOf(1f, 2f, 3f, 5f)

    fun nextPlayback(current: Float): Float =
        playbackOptions[(playbackOptions.indexOf(current) + 1).mod(playbackOptions.size)]

    /** 长按必须在当前基础速度上再加速；当前已是最高档时保持 5x。 */
    fun boostFor(current: Float): Float = when (current) {
        1f -> 2f
        2f -> 3f
        3f -> 5f
        else -> 5f
    }
}
