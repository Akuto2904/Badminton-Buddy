package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Scoreboard
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** The whole window, system bars included, so it stays the same when the app's own bars come and go. */
internal data class WindowShape(val width: Dp, val height: Dp) {
    /** Wider than tall, and too short to be anything but a phone on its side. */
    val isPhoneSideways: Boolean get() = width > height && height < 480.dp

    /**
     * Tabs down the side instead of along the bottom: tablets, unfolded phones and phones on their side.
     * Google's own default keeps the bottom bar on a sideways phone, but there it hides much of the court.
     */
    val usesRail: Boolean get() = width >= 600.dp || isPhoneSideways
}

/**
 * The tabs around the screen on show: along the bottom, or down the side where the [window] is wide.
 * [showTabs] is false while something has the whole screen. The [content] keeps its place in all of these,
 * so nothing in it is lost when the phone turns.
 */
@Composable
internal fun AppTabsLayout(
    window: WindowShape,
    selected: AppTab,
    showTabs: Boolean,
    onSelect: (AppTab) -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    // A sideways phone has its camera hole at the side, which the system bars alone don't cover.
    val insets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.displayCutout)
    val showRail = showTabs && window.usesRail
    Row(Modifier.fillMaxSize()) {
        if (showRail) TabRail(selected, insets.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start), onSelect)
        Scaffold(
            // The rail already keeps clear of the screen's edge.
            modifier = Modifier.weight(1f)
                .then(if (showRail) Modifier.consumeWindowInsets(insets.only(WindowInsetsSides.Start)) else Modifier),
            contentWindowInsets = insets,
            bottomBar = { if (showTabs && !showRail) TabBar(selected, onSelect) },
            content = content
        )
    }
}

@Composable
private fun TabBar(selected: AppTab, onSelect: (AppTab) -> Unit) {
    NavigationBar {
        AppTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { TabIcon(tab, tab == selected) },
                label = { TabLabel(tab) }
            )
        }
    }
}

@Composable
private fun TabRail(selected: AppTab, insets: WindowInsets, onSelect: (AppTab) -> Unit) {
    NavigationRail(containerColor = NavigationBarDefaults.containerColor, windowInsets = insets) {
        // Scrolls, because five tabs with large text are taller than a phone on its side.
        Column(
            Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppTab.entries.forEach { tab ->
                val visible = remember { BringIntoViewRequester() }
                if (tab == selected) LaunchedEffect(Unit) { visible.bringIntoView() }
                NavigationRailItem(
                    modifier = Modifier.bringIntoViewRequester(visible),
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    icon = { TabIcon(tab, tab == selected) },
                    label = { TabLabel(tab) }
                )
            }
        }
    }
}

/** Decorative: the label beside it already names the tab for screen readers. */
@Composable
private fun TabIcon(tab: AppTab, selected: Boolean) = Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null)

/** One line at any text size: at the largest sizes the label shrinks just enough to fit. */
@Composable
private fun TabLabel(tab: AppTab) = Text(
    tab.label,
    maxLines = 1,
    softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = LocalTextStyle.current.fontSize)
)

private val AppTab.icon: ImageVector
    get() = when (this) {
        AppTab.TODAY -> Icons.Outlined.Today
        AppTab.TRAIN -> Icons.AutoMirrored.Filled.DirectionsRun
        AppTab.MATCH -> Icons.Outlined.Scoreboard
        AppTab.LEARN -> Icons.Outlined.School
        AppTab.YOU -> Icons.Outlined.Person
    }

private val AppTab.selectedIcon: ImageVector
    get() = when (this) {
        AppTab.TODAY -> Icons.Filled.Today
        AppTab.TRAIN -> Icons.AutoMirrored.Filled.DirectionsRun
        AppTab.MATCH -> Icons.Filled.Scoreboard
        AppTab.LEARN -> Icons.Filled.School
        AppTab.YOU -> Icons.Filled.Person
    }

/** Sends an event when the tab on show is tapped again and there is nothing to close. */
internal val LocalTabReselected = staticCompositionLocalOf<Flow<Unit>> { emptyFlow() }

/** Runs [action] when the player taps the tab they are already on. */
@Composable
internal fun OnTabReselected(action: suspend () -> Unit) {
    val current by rememberUpdatedState(action)
    val reselected = LocalTabReselected.current
    LaunchedEffect(reselected) { reselected.collect { current() } }
}

/** For a tab's first screen: tapping its tab again scrolls back to the top. */
@Composable
internal fun ScrollToTopOnReselect(list: LazyListState) = OnTabReselected { list.animateScrollToItem(0) }
