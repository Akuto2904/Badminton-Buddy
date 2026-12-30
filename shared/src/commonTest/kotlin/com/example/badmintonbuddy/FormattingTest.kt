package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals

class FormattingTest {
    @Test
    fun tenthsKeepTheirSignAndOneDecimal() {
        assertEquals("2.4", formatTenths(24))
        assertEquals("0.0", formatTenths(0))
        assertEquals("-0.3", formatTenths(-3))
        assertEquals("-12.0", formatTenths(-120))
    }

    @Test
    fun progressFiguresNeverShowMinusZero() {
        assertEquals("0.0", ProgressStats.oneDecimal(-0.04f))
        assertEquals("-0.3", ProgressStats.oneDecimal(-0.25f))
        assertEquals("2.1", ProgressStats.oneDecimal(2.1f))
    }

    @Test
    fun fullDatesAreCorrectAcrossLeapYears() {
        fun utcDate(millis: Long) = LocalDays.fullDate(LocalDays.epochDay(millis, UtcOffsetAt.fixed(0)))
        assertEquals("1 Jan 1970", utcDate(0))
        assertEquals("29 Feb 2024", utcDate(1_709_164_800_000))
    }

    @Test
    fun countsUseTheRightWord() {
        assertEquals("1 match", counted(1, "match", "matches"))
        assertEquals("0 drills", counted(0L, "drill"))
        assertEquals("12 matches", counted(12, "match", "matches"))
    }

    @Test
    fun savedItemsAreCountedOnProfile() {
        assertEquals("Nothing saved yet", savedItemsSummary(0, 0))
        assertEquals("1 drill setup", savedItemsSummary(1, 0))
        assertEquals("2 drill setups, 1 favourite", savedItemsSummary(2, 1))
    }

    @Test
    fun displaySettingsAreSummedUpInOneLine() {
        assertEquals("Follows the phone, standard text", displaySummary(ThemeMode.SYSTEM, highContrast = false, textScale = 1f))
        assertEquals("Light, standard text", displaySummary(ThemeMode.LIGHT, highContrast = false, textScale = 1f))
        assertEquals("Dark, high contrast, largest text", displaySummary(ThemeMode.DARK, highContrast = true, textScale = 2f))
    }

    @Test
    fun recentDaysAreNamedAndOldOnesCarryTheYear() {
        val today = ProgressFixtures.epochDay(2026, 1, 2)
        assertEquals("Today", LocalDays.friendlyDay(today, today))
        assertEquals("Yesterday", LocalDays.friendlyDay(today - 1, today))
        assertEquals("31 Dec 2025", LocalDays.friendlyDay(today - 2, today))
        assertEquals("3 Nov", LocalDays.friendlyDay(ProgressFixtures.epochDay(2026, 11, 3), ProgressFixtures.epochDay(2026, 11, 30)))
    }

    @Test
    fun cornersSurviveBeingStored() {
        val corners = listOf(CourtDirection.BACK_RIGHT, CourtDirection.FRONT_LEFT)
        assertEquals("BACK_RIGHT,FRONT_LEFT", CourtDirection.encode(corners))
        assertEquals(corners, CourtDirection.decode(CourtDirection.encode(corners)))
        // Spaces, unknown names and an empty value come from older or damaged data.
        assertEquals(listOf(CourtDirection.MIDDLE_LEFT), CourtDirection.decode(" MIDDLE_LEFT ,NET_CORD,"))
        assertEquals(emptyList(), CourtDirection.decode(""))
    }
}
