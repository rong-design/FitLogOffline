package com.fitlog.offline.domain

object InteractionThresholds {
    const val DESTRUCTIVE_SWIPE_FRACTION = 2f / 3f

    fun destructiveSwipe(screenWidth: Float): Float =
        screenWidth.coerceAtLeast(0f) * DESTRUCTIVE_SWIPE_FRACTION
}
