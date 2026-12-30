package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WeeklyGoalTest {
    /** December 2026: the 14th is a Monday. */
    private fun dec(day: Int) = ProgressFixtures.epochDay(2026, 12, day)
    private fun goal(today: Int, vararg days: Int, goalDays: Int = 3) = WeeklyGoal.of(days.map(::dec).toSet(), goalDays, dec(today))

    @Test
    fun countsTheDaysTrainedSinceMonday() {
        val goal = goal(17, 13, 14, 16) // Sunday belongs to the week before
        assertEquals(setOf(0, 2), goal.trained)
        assertEquals(3, goal.today)
        assertFalse(goal.isMet)
        assertEquals("2 of 3 days", goal.text)
        assertEquals("Weekly goal: 2 of 3 days trained, Monday, Wednesday", goal.spoken)
    }

    @Test
    fun trainingMoreThanTheGoalStillCounts() {
        val goal = goal(20, 14, 15, 16, 20)
        assertTrue(goal.isMet)
        assertEquals("Goal met: 4 days", goal.text)
        assertEquals("Weekly goal: 4 of 3 days trained, Monday, Tuesday, Wednesday, Sunday. Goal met", goal.spoken)
    }

    @Test
    fun aWeekWithNothingYetReadsAsZero() {
        assertEquals("0 of 3 days", goal(14).text)
        assertEquals("Weekly goal: 0 of 1 day trained", goal(14, goalDays = 1).spoken)
    }

    @Test
    fun restDaysDontBreakTheRunOfWeeks() {
        val twoWeeks = intArrayOf(1, 3, 5, /* next week */ 7, 10, 13)
        assertEquals(2, goal(14, *twoWeeks).weeksInARow) // the new week has only started
        assertEquals(2, goal(20, *twoWeeks, 14, 15).weeksInARow) // not met yet, but not over
        assertEquals(3, goal(20, *twoWeeks, 14, 15, 20).weeksInARow)
        assertEquals(0, goal(21, *twoWeeks).weeksInARow) // a whole week was missed
    }

    @Test
    fun aHigherGoalHoldsEarlierWeeksToIt() {
        assertEquals(1, goal(14, 7, 8, 9).weeksInARow)
        assertEquals(0, goal(14, 7, 8, 9, goalDays = 4).weeksInARow)
    }
}
