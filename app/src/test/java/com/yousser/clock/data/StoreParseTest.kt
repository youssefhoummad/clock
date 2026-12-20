package com.yousser.clock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreParseTest {
    @Test
    fun nullOrEmptyListIsEmptyAndNotDamaged() {
        assertEquals(0, Store.parseAlarms(null).alarms.size)
        assertFalse(Store.parseAlarms(null).damaged)
        assertFalse(Store.parseAlarms("[]").damaged)
    }

    @Test
    fun brokenMiddleEntryIsSkippedAndOthersKept() {
        val raw = """[
            {"id":1,"h":7,"m":30,"on":true,"days":0,"ring":"","vib":true,"del":false,"label":"a"},
            {"id":2,"h":"not a number"},
            {"id":3,"h":21,"m":5,"on":false,"days":62,"ring":"","vib":false,"del":true,"label":""}
        ]"""
        val read = Store.parseAlarms(raw)
        assertTrue(read.damaged)
        assertEquals(listOf(1, 3), read.alarms.map { it.id })
        assertEquals(21, read.alarms[1].hour)
        assertEquals(62, read.alarms[1].daysMask)
    }

    @Test
    fun notAJsonArrayIsDamagedAndEmpty() {
        val read = Store.parseAlarms("{this is not json")
        assertTrue(read.damaged)
        assertEquals(0, read.alarms.size)
    }
}
