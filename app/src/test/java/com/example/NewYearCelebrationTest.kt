package com.example

import com.example.guard.NewYearCelebration
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewYearCelebrationTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val dhaka = TimeZone.getTimeZone("Asia/Dhaka")

    @Test
    fun targetIsLocalMidnightOnNewYearsDay2027() {
        assertEquals(1798761600000L, NewYearCelebration.targetMillis(2027, utc))
        assertEquals(1798740000000L, NewYearCelebration.targetMillis(2027, dhaka))
    }

    @Test
    fun windowOpensAtMidnightAndLastsThroughNewYearsDay() {
        val start = NewYearCelebration.targetMillis(2027, dhaka)
        assertFalse(NewYearCelebration.isCelebrationWindow(start - 1, 2027, dhaka))
        assertTrue(NewYearCelebration.isCelebrationWindow(start, 2027, dhaka))
        assertTrue(NewYearCelebration.isCelebrationWindow(start + 12 * 60 * 60 * 1000L, 2027, dhaka))
        assertFalse(NewYearCelebration.isCelebrationWindow(start + 24 * 60 * 60 * 1000L, 2027, dhaka))
    }

    @Test
    fun windowEndsExactlyOneDayAfterMidnight() {
        val start = NewYearCelebration.targetMillis(2027, utc)
        assertEquals(start + 24 * 60 * 60 * 1000L, NewYearCelebration.windowEndMillis(2027, utc))
    }
}
