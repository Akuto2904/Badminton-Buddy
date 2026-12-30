package com.example.badmintonbuddy

import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.SavedTrainingSection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppNavigatorTest {
    private val start = AppNavigator()

    /** Match history › a match on Match, Settings on You, and Learn on show at its first screen. */
    private val busy = start
        .select(AppTab.MATCH).open(MATCH_HISTORY_DESTINATION).open(matchDestination(9))
        .select(AppTab.YOU).open(SETTINGS_DESTINATION)
        .select(AppTab.LEARN)

    @Test
    fun startsOnTodaysFirstScreen() {
        assertEquals(AppTab.TODAY, start.tab)
        assertNull(start.screen)
        assertFalse(start.canGoBack, "Back leaves the app")
    }

    @Test
    fun tabsAreInOrderWithTheirNames() {
        assertEquals(listOf("Today", "Train", "Match", "Learn", "You"), AppTab.entries.map { it.label })
    }

    @Test
    fun switchingTabsKeepsWhatWasOpenInEach() {
        assertNull(busy.screen)
        assertEquals(matchDestination(9), busy.select(AppTab.MATCH).screen)
        assertEquals(SETTINGS_DESTINATION, busy.select(AppTab.YOU).screen)
        assertEquals(MATCH_HISTORY_DESTINATION, busy.select(AppTab.YOU).select(AppTab.MATCH).back().screen)
    }

    @Test
    fun tappingTheTabOnShowGoesToItsFirstScreenOnly() {
        val match = busy.select(AppTab.MATCH).select(AppTab.MATCH)
        assertEquals(AppTab.MATCH, match.tab)
        assertNull(match.screen)
        assertEquals(SETTINGS_DESTINATION, match.select(AppTab.YOU).screen, "other tabs keep theirs")
    }

    @Test
    fun backGoesUpWithinTheTabThenToTodayThenOut() {
        var now = busy.select(AppTab.MATCH)
        val seen = mutableListOf<Pair<AppTab, String?>>()
        while (now.canGoBack) {
            now = now.back()
            seen += now.tab to now.screen
        }
        assertEquals(
            listOf(AppTab.MATCH to MATCH_HISTORY_DESTINATION, AppTab.MATCH to null, AppTab.TODAY to null),
            seen
        )
    }

    @Test
    fun backToTodayShowsWhatWasOpenThere() {
        val now = start.open(PROGRESS_DESTINATION).select(AppTab.TRAIN).back()
        assertEquals(AppTab.TODAY, now.tab)
        assertEquals(PROGRESS_DESTINATION, now.screen)
        assertTrue(now.canGoBack)
        assertFalse(now.back().canGoBack)
    }

    @Test
    fun aPageOpenedFromAnotherTabGoesBackToWhereItWasTapped() {
        val fromToday = start.open(PROGRESS_DESTINATION)
        assertEquals(AppTab.TODAY to null, fromToday.back().let { it.tab to it.screen })
        val rulesFromMatch = start.select(AppTab.MATCH).open(RULES_DESTINATION)
        assertEquals(AppTab.MATCH to null, rulesFromMatch.back().let { it.tab to it.screen })
        val guide = start.select(AppTab.YOU).open(SAVED_ITEMS_DESTINATION).open("Racquets")
        assertEquals(SAVED_ITEMS_DESTINATION, guide.back().screen)
    }

    @Test
    fun doubleTapsOpenAndCloseOnce() {
        val open = start.open(PROGRESS_DESTINATION).open(PROGRESS_DESTINATION)
        assertNull(open.back().screen)
        val sessions = start.select(AppTab.YOU).open(TRAINING_HISTORY_DESTINATION).open(trainingSessionDestination(4))
        val closed = sessions.close(trainingSessionDestination(4)).close(trainingSessionDestination(4))
        assertEquals(TRAINING_HISTORY_DESTINATION, closed.screen)
    }

    @Test
    fun startingADrillOrMatchOpensThatTabsFirstScreen() {
        val history = start.open(PROGRESS_DESTINATION).goTo(AppTab.TRAIN)
        assertEquals(AppTab.TRAIN to null, history.let { it.tab to it.screen })
        assertEquals(PROGRESS_DESTINATION, history.select(AppTab.TODAY).screen)
        val resumed = busy.select(AppTab.MATCH).goTo(AppTab.MATCH)
        assertNull(resumed.screen, "the scoreboard, not the match page it was resumed from")
    }

    @Test
    fun notificationsOpenTheirTab() {
        val reminder = busy.select(AppTab.TODAY).open(PROGRESS_DESTINATION).select(AppTab.YOU).openedFor(AppTab.TODAY, drillOnScreen = false)
        assertEquals(AppTab.TODAY to null, reminder.let { it.tab to it.screen })
        assertEquals(SETTINGS_DESTINATION, reminder.select(AppTab.YOU).screen)
        assertEquals(AppTab.TRAIN, busy.openedFor(AppTab.TRAIN, drillOnScreen = true).tab)
    }

    @Test
    fun aRunningDrillComesBeforeAReminder() {
        val open = start.select(AppTab.TRAIN).open(WARM_UP_DESTINATION).select(AppTab.LEARN)
        listOf(AppTab.TODAY, AppTab.TRAIN, null).forEach { requested ->
            assertEquals(AppTab.TRAIN to null, open.openedFor(requested, drillOnScreen = true).let { it.tab to it.screen })
        }
    }

    @Test
    fun openingTheAppAsUsualChangesNothing() {
        assertEquals(busy, busy.openedFor(null, drillOnScreen = false))
    }

    @Test
    fun aRequestWaitsUntilItIsTaken() {
        assertNull(TabRequests.requested.value)
        TabRequests.request(AppTab.TRAIN)
        assertEquals(AppTab.TRAIN, TabRequests.requested.value)
        TabRequests.done()
        assertNull(TabRequests.requested.value)
    }

    @Test
    fun comesBackTheSameAfterAndroidClosedTheApp() {
        listOf(start, busy, busy.select(AppTab.MATCH)).forEach { assertEquals(it, AppNavigator.restore(it.save())) }
        // Destinations can hold colons and share codes of their own.
        val odd = start.select(AppTab.TRAIN).open(SHARE_DRILL_PREFIX + "BB1:a:b").select(AppTab.YOU)
        assertEquals(SHARE_DRILL_PREFIX + "BB1:a:b", AppNavigator.restore(odd.save()).select(AppTab.TRAIN).screen)
    }

    @Test
    fun aDamagedSavedPlaceOpensToday() {
        assertEquals(start, AppNavigator.restore(emptyList()))
        assertEquals(start, AppNavigator.restore(listOf("HOME", "PROFILE:Settings", "nonsense")))
    }

    @Test
    fun everyOpenScreenHasItsOwnPlace() {
        assertEquals(AppTab.entries.size + 3, busy.places.size)
        assertTrue(busy.place in busy.places)
        val twice = start.open(PROGRESS_DESTINATION).select(AppTab.YOU).open(PROGRESS_DESTINATION)
        assertFalse(twice.place == twice.select(AppTab.TODAY).place, "Progress on Today and on You are separate")
        val closed = twice.places - twice.back().places
        assertEquals(setOf(twice.place), closed)
    }

    @Test
    fun techniqueTopicsAndTheirVideosHaveDestinations() {
        listOf(TechniqueDestination("Serving"), TechniqueDestination("Court Movement", "dQw4w9_-Xc")).forEach {
            assertEquals(it, TechniqueDestination.from(it.destination))
        }
        assertNull(TechniqueDestination.from(RULES_DESTINATION))
    }

    @Test
    fun favouritesOpenTheirPage() {
        fun saved(id: String, category: String) = SavedTrainingSection(0, id, category, "", "", "")
        assertEquals("Strings & Tension", destinationForSavedSection(saved("equipment:x", EQUIPMENT_CATEGORY_PREFIX + "Strings & Tension")))
        assertEquals(
            TechniqueDestination("Serving"),
            TechniqueDestination.from(destinationForSavedSection(saved("technique-category:Serving", "Serving")))
        )
        assertEquals(
            TechniqueDestination("Serving", "abc123"),
            TechniqueDestination.from(destinationForSavedSection(saved(VIDEO_BOOKMARK_PREFIX + "abc123", "Serving")))
        )
    }

    @Test
    fun wideWindowsAndSidewaysPhonesGetTheRail() {
        val rail = mapOf(
            WindowShape(360.dp, 800.dp) to false,
            WindowShape(800.dp, 360.dp) to true,
            WindowShape(568.dp, 320.dp) to true,
            WindowShape(673.dp, 841.dp) to true,
            WindowShape(1280.dp, 800.dp) to true,
            // Half of a split screen.
            WindowShape(500.dp, 500.dp) to false
        )
        assertEquals(rail, rail.mapValues { it.key.usesRail })
        assertTrue(WindowShape(800.dp, 360.dp).isPhoneSideways)
        assertFalse(WindowShape(1280.dp, 800.dp).isPhoneSideways)
    }
}
