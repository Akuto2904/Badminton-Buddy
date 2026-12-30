package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.badmintonbuddy.db.SavedTrainingSection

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
    val darkModeEnabled by SettingsRepository.darkModeEnabled.collectAsState()
    val textScale by SettingsRepository.textScale.collectAsState()
    val restoreChecking by AutoRestoreStatus.checking.collectAsState()
    val restoreMessage by AutoRestoreStatus.message.collectAsState()

    val forestLight = lightColorScheme(
        primary = Color(0xFF00634B),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD6F5E9),
        onPrimaryContainer = Color(0xFF003B2B),
        secondary = Color(0xFF28785F),
        onSecondary = Color.White,
        background = Color(0xFFF8F8F5),
        onBackground = Color(0xFF191C19),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF202421),
        surfaceVariant = Color(0xFFEEF1EC),
        onSurfaceVariant = Color(0xFF4C554F),
        outline = Color(0xFFB7C3BB)
    )
    val forestDark = darkColorScheme(
        primary = Color(0xFF75D9B5),
        onPrimary = Color(0xFF003829),
        primaryContainer = Color(0xFF00523F),
        onPrimaryContainer = Color(0xFFD6F5E9),
        secondary = Color(0xFFA3DCC7),
        background = Color(0xFF111714),
        onBackground = Color(0xFFEEF4F0),
        surface = Color(0xFF1A221E),
        onSurface = Color(0xFFEEF4F0),
        surfaceVariant = Color(0xFF28352E),
        onSurfaceVariant = Color(0xFFC1CDC5),
        outline = Color(0xFF7A8B80)
    )
    val contrastColors = darkColorScheme(
        primary = Color(0xFFFFFF00),
        onPrimary = Color.Black,
        // Dark containers keep yellow accents and white text readable (Material defaults are purple).
        primaryContainer = Color(0xFF2A2A00),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFFFFF00),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF2A2A00),
        onSecondaryContainer = Color.White,
        background = Color.Black,
        onBackground = Color.White,
        surface = Color(0xFF121212),
        onSurface = Color.White,
        surfaceVariant = Color(0xFF242424),
        onSurfaceVariant = Color.White,
        outline = Color.White
    )
    val baseDensity = LocalDensity.current

    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density,
            fontScale = (baseDensity.fontScale * textScale).coerceAtMost(2f)
        )
    ) {
        MaterialTheme(
            colorScheme = when {
                highContrastEnabled -> contrastColors
                darkModeEnabled -> forestDark
                else -> forestLight
            }
        ) {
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
                            SettingsRepository.setPlayerName(name)
                            SettingsRepository.setSkillLevel(skill)
                            SettingsRepository.setOnboardingComplete(true)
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
                    // The drill outlives the activity: reopening the app mid-drill goes straight to it.
                    LaunchedEffect(Unit) {
                        if (footworkViewModel.uiState.session.isDrillActive) {
                            destination = null
                            selectedTabIndex = FOOTWORK_TAB
                        }
                    }
                    val drillRunning = destination == null && selectedTabIndex == FOOTWORK_TAB &&
                        footworkViewModel.uiState.session.isDrillActive
                    // System Back: sub-screen → its parent; running drill → pause, then end; other tab → Home.
                    // Only Back on the Home tab root exits the app.
                    NavigationBackHandler(
                        state = rememberNavigationEventState(NavigationEventInfo.None),
                        isBackEnabled = destination != null || drillRunning || selectedTabIndex != HOME_TAB,
                        onBackCompleted = {
                            when {
                                // Match History returns to wherever it was opened from (Scorekeeping, Home or Profile).
                                destination == MATCH_HISTORY_DESTINATION -> destination = matchHistoryReturn
                                destination != null -> destination = backDestinationFor(destination)
                                selectedTabIndex == FOOTWORK_TAB && footworkViewModel.uiState.session.isDrillActive ->
                                    footworkViewModel.onBackDuringDrill()
                                else -> selectedTabIndex = HOME_TAB
                            }
                        }
                    )
                    Scaffold(
                        bottomBar = {
                            // Hidden during sub-screens and while a drill runs full-screen.
                            if (destination == null && !drillRunning) {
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
                                        onOpenFootwork = { selectedTabIndex = FOOTWORK_TAB },
                                        onQuickStartDrill = {
                                            footworkViewModel.startQuickDrill()
                                            selectedTabIndex = FOOTWORK_TAB
                                        },
                                        onOpenTechnique = { selectedTabIndex = TECHNIQUE_TAB },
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
                                        onOpenSettings = { destination = "Settings" },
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
                                    else -> ProfileScreen(
                                        onSectionSelected = {
                                            if (it == MATCH_HISTORY_DESTINATION) matchHistoryReturn = null
                                            destination = it
                                        },
                                        onOpenFootwork = { selectedTabIndex = FOOTWORK_TAB }
                                    )
                                }

                                // Legacy route (e.g. restored saved state): Footwork now lives on its own tab.
                                currentDestination == "Footwork Setup" -> FootworkScreen(
                                    onBack = { destination = null },
                                    viewModel = footworkViewModel,
                                    onOpen = { destination = it }
                                )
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
                                currentDestination?.startsWith(MATCH_DESTINATION_PREFIX) == true -> {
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
                                currentDestination?.startsWith(PRACTICE_CLIP_DESTINATION_PREFIX) == true -> PracticeClipDetailScreen(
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
                                currentDestination?.startsWith(TRAINING_SESSION_DESTINATION_PREFIX) == true -> {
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
                                currentDestination == "Saved Bookmarks" -> SavedItemsScreen(
                                    onBack = { destination = null },
                                    onPresetSelected = {
                                        initialTechniqueVideoId = null
                                        selectedTabIndex = FOOTWORK_TAB
                                        destination = null
                                    },
                                    onSectionSelected = { section ->
                                        initialTechniqueVideoId = section.sectionId
                                            .takeIf { it.startsWith("technique-video:") }
                                            ?.substringAfter("technique-video:")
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
