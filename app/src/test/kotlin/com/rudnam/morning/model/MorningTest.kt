package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MorningTest {
    @Test fun deletedPomodorosLeaveTheirStartTimes() {
        val m = Morning("2026-12-23", pomodoros = listOf(Pomodoro(1, 2, true), Pomodoro(5, 6, true), Pomodoro(9)), deleted = listOf(3))
        val out = m.delete(setOf(9, 1))
        assertEquals(listOf(Pomodoro(5, 6, true)), out.pomodoros)
        assertEquals(listOf(1L, 3L, 9L), out.deleted)
        assertEquals(m, m.delete(emptySet()))
    }
}
