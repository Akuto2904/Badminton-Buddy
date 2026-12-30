package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.example.badmintonbuddy.db.SavedTrainingSection

/** The first screen of each tab. */
@Composable
internal fun TabScreen(
    tab: AppTab,
    navigation: NavigationState,
    footwork: FootworkViewModel,
    phoneSideways: Boolean,
    onScoreboardFullScreen: (Boolean) -> Unit
) {
    when (tab) {
        AppTab.TODAY -> TodayScreen(
            onQuickStartDrill = {
                footwork.startQuickDrill()
                navigation.goTo(AppTab.TRAIN)
            },
            onTrainCorner = navigation.trainCorner(footwork),
            onOpenScoreboard = { navigation.goTo(AppTab.MATCH) },
            onOpenProgress = { navigation.open(PROGRESS_DESTINATION) },
            onStartPlanSession = navigation::startPlanSession,
            onOpenPlan = { navigation.open(TRAINING_PLAN_DESTINATION) }
        )
        AppTab.TRAIN -> FootworkScreen(footwork, onOpen = navigation::open)
        AppTab.MATCH -> ScorekeepingScreen(
            phoneSideways = phoneSideways,
            onFullScreenChange = onScoreboardFullScreen,
            onOpenHistory = { navigation.open(MATCH_HISTORY_DESTINATION) },
            onOpenRules = { navigation.open(RULES_DESTINATION) }
        )
        AppTab.LEARN -> LearnScreen(onOpen = navigation::open)
        AppTab.YOU -> YouScreen(onOpen = navigation::open)
    }
}

/** The sub-screen [destination] names. Each closes itself with [NavigationState.close]. */
@Composable
internal fun SubScreen(
    destination: String,
    navigation: NavigationState,
    footwork: FootworkViewModel,
    youtubeApiKey: String
) {
    val close = { navigation.close(destination) }
    when (destination) {
        IMPORT_DRILL_DESTINATION -> ImportDrillScreen(
            onBack = close,
            onUsePattern = {
                footwork.selectPattern(it)
                navigation.goTo(AppTab.TRAIN)
            },
            onUsePreset = {
                footwork.loadShared(it)
                navigation.goTo(AppTab.TRAIN)
            }
        )
        WARM_UP_DESTINATION -> WarmUpScreen(onBack = close)
        TRAINING_PLAN_DESTINATION -> TrainingPlanScreen(
            onBack = close,
            onStartSession = navigation::startPlanSession,
            onSetUp = { navigation.open(planSetUpDestination(it)) },
            onChangeSchedule = { navigation.open(PLAN_SCHEDULE_DESTINATION) },
            onOpenDrill = { navigation.open(trainingSessionDestination(it)) }
        )
        PLAN_SCHEDULE_DESTINATION -> PlanScheduleScreen(onBack = close)
        PRACTICE_CLIPS_DESTINATION -> PracticeClipsScreen(onBack = close, onOpenClip = { navigation.open(practiceClipDestination(it)) })
        MATCH_HISTORY_DESTINATION -> MatchHistoryScreen(onBack = close, onOpenMatch = { navigation.open(matchDestination(it)) })
        RULES_DESTINATION -> RulesScreen(onBack = close)
        EQUIPMENT_DESTINATION -> EquipmentScreen(onBack = close)
        PROGRESS_DESTINATION -> ProgressScreen(onBack = close, onTrainCorner = navigation.trainCorner(footwork))
        TRAINING_HISTORY_DESTINATION -> TrainingHistoryScreen(
            onBack = close,
            onOpenDrill = { navigation.open(trainingSessionDestination(it)) },
            onOpenPlanSession = { navigation.open(planWorkoutDestination(it)) }
        )
        SAVED_ITEMS_DESTINATION -> SavedItemsScreen(
            onBack = close,
            onPresetSelected = { navigation.goTo(AppTab.TRAIN) },
            onSectionSelected = { navigation.open(destinationForSavedSection(it)) }
        )
        SETTINGS_DESTINATION -> ProfileSettingsScreen(onBack = close, onAppDataReset = navigation::startAgain)
        ABOUT_DESTINATION -> AboutScreen(onBack = close)
        else -> OneThingScreen(destination, close, navigation, footwork, youtubeApiKey)
    }
}

/** A page about one thing (a match, a clip, a topic), whose destination also says which one. */
@Composable
private fun OneThingScreen(
    destination: String,
    close: () -> Unit,
    navigation: NavigationState,
    footwork: FootworkViewModel,
    youtubeApiKey: String
) {
    val technique = TechniqueDestination.from(destination)
    val matchId = destination.idAfter(MATCH_DESTINATION_PREFIX)
    val sessionId = destination.idAfter(TRAINING_SESSION_DESTINATION_PREFIX)
    val planWorkoutId = destination.idAfter(PLAN_WORKOUT_DESTINATION_PREFIX)
    when {
        technique != null -> TechniqueVideoScreen(technique.category, youtubeApiKey, onBack = close, initialVideoId = technique.videoId)
        destination in equipmentSections -> EquipmentGuideScreen(section = destination, onBack = close)
        matchId != null -> MatchDetailScreen(matchId, onBack = close, onOpenScoreboard = { navigation.goTo(AppTab.MATCH) })
        sessionId != null -> TrainingSessionDetailScreen(sessionId, onBack = close)
        planWorkoutId != null -> PlanWorkoutScreen(
            planWorkoutId, onBack = close, onOpenDrill = { navigation.open(trainingSessionDestination(it)) }
        )
        destination.startsWith(PLAN_SET_UP_PREFIX) -> PlanSetUpScreen(
            planId = destination.removePrefix(PLAN_SET_UP_PREFIX),
            onBack = close,
            // Today shows the first session, ready to start.
            onStarted = { navigation.goTo(AppTab.TODAY) }
        )
        destination.startsWith(PRACTICE_CLIP_DESTINATION_PREFIX) ->
            PracticeClipDetailScreen(clipId = destination.removePrefix(PRACTICE_CLIP_DESTINATION_PREFIX), onBack = close)
        destination.startsWith(SHARE_DRILL_PREFIX) -> ShareDrillScreen(code = destination.removePrefix(SHARE_DRILL_PREFIX), onBack = close)
        destination.startsWith(PATTERN_BUILDER_PREFIX) -> PatternBuilderScreen(
            target = PatternBuilderTarget.from(destination),
            onBack = close,
            onSaved = {
                footwork.onPatternSaved(it)
                close()
            }
        )
        // Not a page this version has: a place saved by another version of the app.
        else -> LaunchedEffect(destination) { close() }
    }
}

private fun String.idAfter(prefix: String): Long? = if (startsWith(prefix)) removePrefix(prefix).toLongOrNull() else null

/** Opens the plan's next session at its warm-up. It has the whole Train tab until its summary is closed. */
private fun NavigationState.startPlanSession(plan: PlanEnrollment) {
    TrainingPlanSession.runner.open(plan)
    goTo(AppTab.TRAIN)
}

/** Starts a focus drill on a corner at the given pace (seconds per move), and shows it. */
private fun NavigationState.trainCorner(footwork: FootworkViewModel): (CourtDirection, Float) -> Unit = { corner, pace ->
    footwork.startFocusDrill(corner, pace)
    goTo(AppTab.TRAIN)
}

/** The page a favourite opens: a technique topic, one of its videos, or a kind of equipment. */
internal fun destinationForSavedSection(section: SavedTrainingSection): String = when {
    section.category.startsWith(EQUIPMENT_CATEGORY_PREFIX) -> section.category.removePrefix(EQUIPMENT_CATEGORY_PREFIX).trim()
    else -> TechniqueDestination(
        section.category,
        videoId = section.sectionId.takeIf { it.startsWith(VIDEO_BOOKMARK_PREFIX) }?.removePrefix(VIDEO_BOOKMARK_PREFIX)
    ).destination
}
