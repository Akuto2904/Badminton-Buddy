package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TutorialLoadPolicyTest {
    private val cached = listOf(
        YouTubeVideoItem(
            id = YouTubeVideoId("cached-1"),
            snippet = YouTubeVideoSnippet(title = "Saved serve tutorial", description = "From an earlier online visit.")
        )
    )

    @Test
    fun noApiKeyAndNoCacheShowsNoVideosOnlyTheInternetRequiredNotice() {
        val outcome = TutorialLoadPolicy.withoutApiKey(emptyList())
        assertTrue(outcome.videos.isEmpty(), "No bundled fallback videos may be served")
        assertEquals(TutorialLoadPolicy.INTERNET_REQUIRED_MESSAGE, outcome.message)
    }

    @Test
    fun failedOrEmptyFetchWithNoCacheShowsNoVideos() {
        listOf(TutorialLoadPolicy.afterFailure(emptyList()), TutorialLoadPolicy.afterEmptyResults(emptyList()))
            .forEach { outcome ->
                assertTrue(outcome.videos.isEmpty())
                assertEquals(TutorialLoadPolicy.INTERNET_REQUIRED_MESSAGE, outcome.message)
            }
    }

    @Test
    fun cachedVideosAreStillShownOfflineWithSavedNotice() {
        assertEquals(TutorialLoadOutcome(cached, TutorialLoadPolicy.SAVED_TUTORIALS_MESSAGE), TutorialLoadPolicy.withoutApiKey(cached))
        assertEquals(TutorialLoadOutcome(cached, TutorialLoadPolicy.REFRESH_FAILED_MESSAGE), TutorialLoadPolicy.afterFailure(cached))
        assertEquals(TutorialLoadOutcome(cached, TutorialLoadPolicy.NO_NEW_RESULTS_MESSAGE), TutorialLoadPolicy.afterEmptyResults(cached))
    }

    @Test
    fun everyCategoryStillHasAWrittenGuideForTheNoVideoState() {
        listOf("Serving", "Court Movement", "Positioning", "Shot Selection").forEach {
            assertNotNull(TechniqueGuides.forCategory(it), "Written guide missing for $it")
        }
    }

    @Test
    fun quickStartDrillIsASimpleRepBasedAllCornerDrill() {
        assertEquals(DrillGoalMode.REPS, QUICK_START_DRILL.goalMode)
        assertEquals(1, QUICK_START_DRILL.totalSets)
        assertEquals(CourtDirection.ALL, QUICK_START_DRILL.selectedDirections)
        assertTrue(QUICK_START_DRILL.targetReps > 0)
        assertTrue(!QUICK_START_DRILL.fakeCuesEnabled && !QUICK_START_DRILL.movementVarianceEnabled)
    }
}
