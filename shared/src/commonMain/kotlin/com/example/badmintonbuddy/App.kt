package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.unit.sp
import com.example.badmintonbuddy.db.SavedTrainingSection

/**
 * The whole app: theme, onboarding, bottom tabs and every sub-screen. [youtubeApiKey] may be empty, which
 * only turns video search off.
 */
@Composable
fun App(youtubeApiKey: String = "") {
    var selectedTabIndex by rememberSaveable { mutableStateOf(0) }
    var destination by rememberSaveable { mutableStateOf<String?>(null) }
    var initialTechniqueVideoId by rememberSaveable { mutableStateOf<String?>(null) }
    // Where Back from Match History goes: Scorekeeping if opened there, otherwise the tab root.
    var matchHistoryReturn by rememberSaveable { mutableStateOf<String?>(null) }
    val onboardingComplete by SettingsRepository.onboardingComplete.collectAsState()
    // Held in the platform (activity) store so it survives rotation. Leaving or entering onboarding
    // (e.g. after "Reset all app data") clears every screen ViewModel, so no in-progress state survives.
    val screenViewModels: ScreenViewModels = viewModel(key = "screen-view-models") { ScreenViewModels() }
    screenViewModels.bindTo(onboardingComplete)
    val playerName by SettingsRepository.playerName.collectAsState()
    val highContrastEnabled by SettingsRepository.highContrastMode.collectAsState()
    val textScale by SettingsRepository.textScale.collectAsState()
    val restoreChecking by AutoRestoreStatus.checking.collectAsState()
    val restoreMessage by AutoRestoreStatus.message.collectAsState()

    AppTheme(highContrast = highContrastEnabled, dark = appIsDark(), textScale = textScale) {
        // Screen ViewModels (scoreboard, drill, etc.) live in a store that is cleared when app
        // data is reset, so in-progress state never outlives the data it belongs to.
        CompositionLocalProvider(LocalViewModelStoreOwner provides screenViewModels) {
            // Shown once, after an automatic restore on a new install.
            restoreMessage?.let { text ->
                AlertDialog(
                    onDismissRequest = AutoRestoreStatus::dismissMessage,
                    title = { Text("Welcome back") },
                    text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
                    confirmButton = { TextButton(onClick = AutoRestoreStatus::dismissMessage) { Text("OK") } }
                )
            }
            // First launch (or after a reset): onboarding, then Home. Later launches open Home.
            if (!onboardingComplete && restoreChecking) {
                // A fresh install may be restoring its automatic backup; onboarding waits for that.
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            } else if (!onboardingComplete) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    WelcomeOnboardingScreen { name, skill ->
                        destination = null
                        selectedTabIndex = HOME_TAB
                        SettingsRepository.completeOnboarding(name, skill, PlatformDrillSounds.spokenSupported)
                    }
                }
            } else {
                val footworkViewModel: FootworkViewModel = viewModel(key = "footwork") { FootworkViewModel() }
                val drillCues by SettingsRepository.drillCues.collectAsState()
                // Spoken calls are loaded ahead, so Quick Start can call the first corner on time.
                val drillAudio by SettingsRepository.audioEnabled.collectAsState()
                LaunchedEffect(
                    drillAudio, drillCues.cueStyle, drillCues.splitStepEnabled, drillCues.callShots, drillCues.cornerLabels
                ) { footworkViewModel.preloadCues() }
                // A drill has the whole screen from its start until its summary is closed. Derived, because the
                // session changes several times a second while a drill runs.
                val drillOnScreen by remember(footworkViewModel) {
                    derivedStateOf { footworkViewModel.uiState.session.let { it.isDrillActive || it.finished != null } }
                }
                // The drill outlives the activity: reopening the app goes straight to it, or to its summary.
                LaunchedEffect(Unit) {
                    if (drillOnScreen) {
                        destination = null
                        selectedTabIndex = FOOTWORK_TAB
                    }
                }
                val fullScreen = destination == null && selectedTabIndex == FOOTWORK_TAB && drillOnScreen
                // System Back: sub-screen → its parent; running drill → pause, then end; its summary → setup;
                // other tab → Home. Only Back on the Home tab root exits the app.
                NavigationBackHandler(
                    state = rememberNavigationEventState(NavigationEventInfo.None),
                    isBackEnabled = destination != null || selectedTabIndex != HOME_TAB,
                    onBackCompleted = {
                        when {
                            // Match History returns to wherever it was opened from (Scorekeeping, Home or Profile).
                            destination == MATCH_HISTORY_DESTINATION -> destination = matchHistoryReturn
                            destination != null -> destination = backDestinationFor(destination)
                            fullScreen -> footworkViewModel.onBack()
                            else -> selectedTabIndex = HOME_TAB
                        }
                    }
                )
                Scaffold(
                    // A sideways phone has its camera hole at the side, which the system bars alone don't cover.
                    contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.displayCutout),
                    bottomBar = {
                        if (destination == null && !fullScreen) {
                            BottomNavigationBar(
                                selectedIndex = selectedTabIndex,
                                onTabSelected = { selectedTabIndex = it }
                            )
                        }
                    }
                ) { innerPadding ->
                    // Edge-to-edge: the Scaffold pads for the system bars; imePadding keeps text
                    // fields (player name, backup passwords) above the keyboard without counting
                    // the navigation bar twice.
                    Surface(
                        modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                            .imePadding().fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        val currentDestination = destination
                        when {
                            currentDestination == null -> when (selectedTabIndex) {
                                HOME_TAB -> HomeDashboardScreen(
                                    playerName = playerName.ifBlank { "Player" },
                                    onQuickStartDrill = {
                                        footworkViewModel.startQuickDrill()
                                        selectedTabIndex = FOOTWORK_TAB
                                    },
                                    onTrainCorner = { corner, pace ->
                                        footworkViewModel.startFocusDrill(corner, pace)
                                        selectedTabIndex = FOOTWORK_TAB
                                    },
                                    onOpenScorekeeping = { destination = SCOREKEEPING_DESTINATION },
                                    onOpenMatchHistory = {
                                        matchHistoryReturn = null
                                        destination = MATCH_HISTORY_DESTINATION
                                    },
                                    onOpenRules = { destination = RULES_DESTINATION },
                                    onOpenEquipment = { destination = EQUIPMENT_DESTINATION },
                                    onOpenWarmUp = { destination = WARM_UP_DESTINATION },
                                    onOpenPracticeClips = { destination = PRACTICE_CLIPS_DESTINATION },
                                    // Opens Settings directly over Home, so Back returns to Home.
                                    onOpenSettings = { destination = SETTINGS_DESTINATION },
                                    // Over Home, so Back returns to Home (from Profile it returns to Profile).
                                    onOpenProgress = { destination = PROGRESS_DESTINATION },
                                    onOpenTrainingHistory = { destination = TRAINING_HISTORY_DESTINATION },
                                    onOpenSession = { destination = trainingSessionDestination(it) },
                                    onOpenMatch = {
                                        // Back: match → Match History → Home.
                                        matchHistoryReturn = null
                                        destination = matchDestination(it)
                                    }
                                )
                                TECHNIQUE_TAB -> TechniqueScreen(onCategorySelected = {
                                    initialTechniqueVideoId = null
                                    destination = it
                                })
                                FOOTWORK_TAB -> FootworkScreen(viewModel = footworkViewModel, onOpen = { destination = it })
                                else -> ProfileScreen(onSectionSelected = {
                                    if (it == MATCH_HISTORY_DESTINATION) matchHistoryReturn = null
                                    destination = it
                                })
                            }

                            // Legacy route (e.g. restored saved state): Footwork now lives on its own tab.
                            currentDestination == "Footwork Setup" -> LaunchedEffect(currentDestination) {
                                selectedTabIndex = FOOTWORK_TAB
                                destination = null
                            }
                            // Pattern and sharing screens all open from Footwork and go back to it.
                            currentDestination.startsWith(PATTERN_BUILDER_PREFIX) -> PatternBuilderScreen(
                                target = PatternBuilderTarget.from(currentDestination),
                                onBack = { destination = null },
                                onSaved = {
                                    footworkViewModel.onPatternSaved(it)
                                    destination = null
                                }
                            )
                            currentDestination.startsWith(SHARE_DRILL_PREFIX) -> ShareDrillScreen(
                                code = currentDestination.removePrefix(SHARE_DRILL_PREFIX),
                                onBack = { destination = null }
                            )
                            currentDestination == IMPORT_DRILL_DESTINATION -> ImportDrillScreen(
                                onBack = { destination = null },
                                onUsePattern = {
                                    footworkViewModel.selectPattern(it)
                                    selectedTabIndex = FOOTWORK_TAB
                                    destination = null
                                },
                                onUsePreset = {
                                    footworkViewModel.loadShared(it)
                                    selectedTabIndex = FOOTWORK_TAB
                                    destination = null
                                }
                            )
                            currentDestination == EQUIPMENT_DESTINATION -> EquipmentScreen(
                                onBack = { destination = null }
                            )
                            currentDestination == RULES_DESTINATION -> RulesScreen(
                                onBack = { destination = null }
                            )
                            currentDestination == SCOREKEEPING_DESTINATION -> ScorekeepingScreen(
                                onBack = { destination = null },
                                onOpenHistory = {
                                    matchHistoryReturn = SCOREKEEPING_DESTINATION
                                    destination = MATCH_HISTORY_DESTINATION
                                }
                            )
                            currentDestination == MATCH_HISTORY_DESTINATION -> MatchHistoryScreen(
                                onBack = { destination = matchHistoryReturn },
                                onOpenMatch = { destination = matchDestination(it) }
                            )
                            currentDestination.startsWith(MATCH_DESTINATION_PREFIX) -> {
                                val matchId = currentDestination.removePrefix(MATCH_DESTINATION_PREFIX).toLongOrNull()
                                if (matchId == null) {
                                    LaunchedEffect(currentDestination) { destination = MATCH_HISTORY_DESTINATION }
                                } else {
                                    MatchDetailScreen(
                                        matchId = matchId,
                                        onBack = { destination = MATCH_HISTORY_DESTINATION },
                                        onOpenScoreboard = { destination = SCOREKEEPING_DESTINATION }
                                    )
                                }
                            }
                            currentDestination == WARM_UP_DESTINATION -> WarmUpScreen(
                                onBack = { destination = null }
                            )
                            currentDestination == PRACTICE_CLIPS_DESTINATION -> PracticeClipsScreen(
                                onBack = { destination = null },
                                onOpenClip = { destination = practiceClipDestination(it) }
                            )
                            currentDestination.startsWith(PRACTICE_CLIP_DESTINATION_PREFIX) -> PracticeClipDetailScreen(
                                clipId = currentDestination.orEmpty().removePrefix(PRACTICE_CLIP_DESTINATION_PREFIX),
                                onBack = { destination = PRACTICE_CLIPS_DESTINATION }
                            )
                            currentDestination == PROGRESS_DESTINATION -> ProgressScreen(
                                onBack = { destination = null },
                                onTrainCorner = { corner, pace ->
                                    footworkViewModel.startFocusDrill(corner, pace)
                                    destination = null
                                    selectedTabIndex = FOOTWORK_TAB
                                }
                            )
                            currentDestination == TRAINING_HISTORY_DESTINATION -> TrainingHistoryScreen(
                                onBack = { destination = null },
                                onOpenSession = { destination = trainingSessionDestination(it) }
                            )
                            currentDestination.startsWith(TRAINING_SESSION_DESTINATION_PREFIX) -> {
                                val sessionId = currentDestination.removePrefix(TRAINING_SESSION_DESTINATION_PREFIX).toLongOrNull()
                                if (sessionId == null) {
                                    LaunchedEffect(currentDestination) { destination = TRAINING_HISTORY_DESTINATION }
                                } else {
                                    TrainingSessionDetailScreen(
                                        sessionId = sessionId,
                                        onBack = { destination = TRAINING_HISTORY_DESTINATION }
                                    )
                                }
                            }
                            currentDestination == SETTINGS_DESTINATION -> ProfileSettingsScreen(
                                onBack = { destination = null },
                                onAppDataReset = {
                                    destination = null
                                    selectedTabIndex = HOME_TAB
                                },
                                onOpenAbout = { destination = ABOUT_DESTINATION }
                            )
                            currentDestination == ABOUT_DESTINATION -> AboutScreen(
                                onBack = { destination = SETTINGS_DESTINATION }
                            )
                            currentDestination == SAVED_ITEMS_DESTINATION -> SavedItemsScreen(
                                onBack = { destination = null },
                                onPresetSelected = {
                                    initialTechniqueVideoId = null
                                    selectedTabIndex = FOOTWORK_TAB
                                    destination = null
                                },
                                onSectionSelected = { section ->
                                    initialTechniqueVideoId = section.sectionId
                                        .takeIf { it.startsWith(VIDEO_BOOKMARK_PREFIX) }
                                        ?.substringAfter(VIDEO_BOOKMARK_PREFIX)
                                    destination = destinationForSavedSection(section)
                                }
                            )
                            currentDestination in listOf("Serving", "Court Movement", "Positioning", "Shot Selection") ->
                                TechniqueVideoScreen(
                                    category = currentDestination.orEmpty(),
                                    apiKey = youtubeApiKey,
                                    onBack = { destination = null },
                                    initialVideoId = initialTechniqueVideoId
                                )
                            currentDestination in equipmentSections ->
                                EquipmentGuideScreen(
                                    section = currentDestination.orEmpty(),
                                    onBack = { destination = EQUIPMENT_DESTINATION }
                                )
                            else -> DestinationScreen(currentDestination.orEmpty()) { destination = null }
                        }
                    }
                }
            }
        }
    }
}

const val HOME_TAB = 0
const val TECHNIQUE_TAB = 1
const val FOOTWORK_TAB = 2
const val PROFILE_TAB = 3

private fun destinationForSavedSection(section: SavedTrainingSection): String {
    return if (section.category.startsWith("Equipment • ")) {
        section.category.substringAfter("Equipment • ").trim()
    } else {
        section.category
    }
}

@Composable
private fun BottomNavigationBar(selectedIndex: Int, onTabSelected: (Int) -> Unit) {
    data class TabItem(val label: String, val icon: @Composable () -> Unit)

    // Order must match HOME_TAB, TECHNIQUE_TAB, FOOTWORK_TAB, PROFILE_TAB.
    // Icons are decorative: the visible label already names each tab for screen readers.
    val tabs = listOf(
        TabItem("Home") { Icon(Icons.Default.Home, contentDescription = null) },
        TabItem("Technique") { Icon(Icons.Default.PlayArrow, contentDescription = null) },
        TabItem("Footwork") { Icon(Icons.AutoMirrored.Filled.DirectionsRun, contentDescription = null) },
        TabItem("Profile") { Icon(Icons.Default.Person, contentDescription = null) }
    )

    NavigationBar(modifier = Modifier.fillMaxWidth()) {
        tabs.forEachIndexed { index, tab ->
            NavigationBarItem(
                icon = tab.icon,
                // One line at any text size: at large sizes the label shrinks just enough to fit.
                label = {
                    Text(
                        tab.label,
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = LocalTextStyle.current.fontSize)
                    )
                },
                selected = selectedIndex == index,
                onClick = { onTabSelected(index) }
            )
        }
    }
}

/**
 * ViewModel store for the app's screens. [bindTo] clears all screen ViewModels whenever the
 * onboarding state changes, so resetting app data also drops any in-progress drill or match.
 */
internal class ScreenViewModels : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private var boundOnboarded: Boolean? = null

    fun bindTo(onboarded: Boolean) {
        if (onboarded == boundOnboarded) return
        viewModelStore.clear()
        boundOnboarded = onboarded
    }

    override fun onCleared() {
        viewModelStore.clear()
    }
}
