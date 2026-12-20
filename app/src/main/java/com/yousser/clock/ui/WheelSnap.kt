package com.yousser.clock.ui

import kotlin.math.abs

/**
 * Pure snapping helpers for [WheelPicker], kept free of Compose so they can be unit tested.
 * Each entry is (item index, vertical centre of that item in viewport pixels).
 * Returns the index of the item whose centre is closest to [viewportCentrePx], or null when empty.
 */
fun nearestToCentre(entries: List<Pair<Int, Float>>, viewportCentrePx: Float): Int? =
    entries.minByOrNull { abs(it.second - viewportCentrePx) }?.first

/** Keeps a snap target inside the list so a long fling cannot scroll past either end. */
fun clampIndex(index: Int, count: Int): Int =
    if (count <= 0) 0 else index.coerceIn(0, count - 1)
