package com.yousser.clock.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WheelSnapTest {
    @Test
    fun centreIsTheItemNearestTheViewportCentre() {
        // Item centres in a 260 px viewport whose centre is 130 px; item height 52 px.
        val entries = listOf(0 to 26f, 1 to 78f, 2 to 130f, 3 to 182f, 4 to 234f)
        assertEquals(2, nearestToCentre(entries, 130f))
        assertEquals(1, nearestToCentre(entries, 100f))
        assertEquals(3, nearestToCentre(entries, 170f))
    }

    @Test
    fun partlyVisibleItemsStillPickTheClosest() {
        val entries = listOf(5 to 20f, 6 to 72f)
        assertEquals(6, nearestToCentre(entries, 80f))
    }

    @Test
    fun emptyListHasNoCentre() {
        assertNull(nearestToCentre(emptyList(), 100f))
    }

    @Test
    fun snapTargetIsClampedToTheList() {
        assertEquals(0, clampIndex(-3, 24))
        assertEquals(23, clampIndex(40, 24))
        assertEquals(7, clampIndex(7, 24))
    }
}
