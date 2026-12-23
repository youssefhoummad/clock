package com.yousser.clock.ui

/**
 * Pure snapping helper for [WheelPicker], kept free of Compose so it can be unit tested.
 * Keeps a snap target inside the list so a long fling cannot scroll past either end.
 */
fun clampIndex(index: Int, count: Int): Int =
    if (count <= 0) 0 else index.coerceIn(0, count - 1)
