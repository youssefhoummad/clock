package com.yousser.clock.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RequestCodeTest {
    @Test
    fun snoozeCodeIsDifferentFromRingCode() {
        assertEquals(1_000_000 + 7, Scheduler.snoozeRequestCode(7))
        assertFalse(Scheduler.snoozeRequestCode(7) == 7)
    }

    @Test
    fun cancelCoversRingSnoozeAndPreRing() {
        val codes = Scheduler.pendingRequestCodes(42)
        assertEquals(listOf(42, 1_000_042, 3_000_042), codes)
        assertEquals(3, codes.toSet().size)
    }
}
