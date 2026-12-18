package com.iinastyle.player.player

object PlaybackSpeeds {
    val longPressOptions = listOf(2f, 3f, 5f)

    fun nextLongPress(current: Float): Float =
        longPressOptions[(longPressOptions.indexOf(current) + 1).mod(longPressOptions.size)]
}
