package com.yousser.clock.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WheelSnapTest {
    @Test
    fun snapTargetIsClampedToTheList() {
        assertEquals(0, clampIndex(-3, 24))
        assertEquals(23, clampIndex(40, 24))
        assertEquals(7, clampIndex(7, 24))
    }
}
