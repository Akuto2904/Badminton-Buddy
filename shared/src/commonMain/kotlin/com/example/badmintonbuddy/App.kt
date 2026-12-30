package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * The whole app: theme, onboarding, the five tabs and every sub-screen. [youtubeApiKey] may be empty, which
 * only turns video search off. Where the player is lives in [AppNavigator], the screens are in AppScreens.kt.
 */
@Composable
fun App(youtubeApiKey: String = "") {
    val navigation = rememberNavigationState()
    val onboardingComplete by SettingsRepository.onboardingComplete.collectAsState()
    // Held in the platform (activity) store so it survives rotation. Leaving or entering onboarding
    // (e.g. after "Reset all app data") clears every screen ViewModel, so no in-progress state survives.
    val screenViewModels: ScreenViewModels = viewModel(key = "screen-view-models") { ScreenViewModels() }
    screenViewModels.bindTo(onboardingComplete)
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
            // First launch (or after a reset): onboarding, then Today. Later launches open Today.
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
                        navigation.startAgain()
                        SettingsRepository.completeOnboarding(name, skill, PlatformDrillSounds.spokenSupported)
                    }
                }
            } else {
                TabbedApp(navigation, youtubeApiKey)
            }
        }
    }
}

/** Everything after onboarding: the tabs, the screen on show, and what Back does. */
@Composable
private fun TabbedApp(navigation: NavigationState, youtubeApiKey: String) {
    val footwork: FootworkViewModel = viewModel(key = "footwork") { FootworkViewModel() }
    val drillCues by SettingsRepository.drillCues.collectAsState()
    // Spoken calls are loaded ahead, so Quick start can call the first corner on time.
    val drillAudio by SettingsRepository.audioEnabled.collectAsState()
    LaunchedEffect(
        drillAudio, drillCues.cueStyle, drillCues.splitStepEnabled, drillCues.callShots, drillCues.cornerLabels
    ) { footwork.preloadCues() }
    LaunchedEffect(Unit) { runCatching { DatabaseProvider.repository?.deleteOldTutorials() } }
    // A drill has the whole screen from its start until its summary is closed. Derived, because the
    // session changes several times a second while a drill runs.
    // So has a training plan session, from its warm-up on.
    val planSession = TrainingPlanSession.runner
    val drillOnScreen by remember(footwork) {
        derivedStateOf { planSession.run != null || footwork.uiState.session.let { it.isDrillActive || it.finished != null } }
    }
    LaunchedEffect(navigation) {
        // The drill outlives the activity: reopening the app goes straight to it, or to its summary.
        navigation.openedFor(null, drillOnScreen)
        TabRequests.requested.collect { requested ->
            if (requested != null) {
                navigation.openedFor(requested, drillOnScreen)
                TabRequests.done()
            }
        }
    }

    // A plan session starts from Today and ends there, with the next one on it.
    val planSessionOpen by remember { derivedStateOf { planSession.run != null } }
    LaunchedEffect(navigation) {
        var wasOpen = false
        snapshotFlow { planSession.run != null }.collect { open ->
            if (wasOpen && !open) navigation.goTo(AppTab.TODAY)
            wasOpen = open
        }
    }

    val navigator = navigation.now
    val drillFullScreen = drillOnScreen && navigator.tab == AppTab.TRAIN && navigator.screen == null
    var scoreboardFullScreen by remember { mutableStateOf(false) }
    val reselected = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    // System Back: a running drill pauses, then ends; its summary closes; a sub-screen goes up within its tab;
    // another tab goes to Today. Only Back on Today's first screen leaves the app.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = navigator.canGoBack,
        onBackCompleted = {
            when {
                !drillFullScreen -> navigation.back()
                planSessionOpen -> planSession.onBack()
                else -> footwork.onBack()
            }
        }
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val window = WindowShape(maxWidth, maxHeight)
        AppTabsLayout(
            window = window,
            selected = navigator.tab,
            showTabs = !drillFullScreen && !scoreboardFullScreen,
            onSelect = { tab ->
                // The pattern builder asks before it closes, so its edits aren't lost to a stray tap.
                val screen = navigation.now.screen
                val stays = screen == null || screen.startsWith(PATTERN_BUILDER_PREFIX)
                if (tab == navigation.now.tab && stays) reselected.tryEmit(Unit) else navigation.select(tab)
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
                CompositionLocalProvider(LocalTabReselected provides reselected) {
                    KeepingPlaces(navigator) {
                        val screen = navigator.screen
                        if (screen == null) {
                            TabScreen(navigator.tab, navigation, footwork, window.isPhoneSideways) { scoreboardFullScreen = it }
                        } else {
                            SubScreen(screen, navigation, footwork, youtubeApiKey)
                        }
                    }
                }
            }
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
