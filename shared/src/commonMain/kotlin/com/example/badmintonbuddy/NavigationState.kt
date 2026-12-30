package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retainRetainedValuesStoreRegistry
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue

/** The [AppNavigator] on show. Its rules are all in there; this only holds the latest one. */
@Stable
internal class NavigationState(start: AppNavigator = AppNavigator()) {
    var now by mutableStateOf(start)
        private set

    fun open(destination: String) { now = now.open(destination) }
    fun close(destination: String) { now = now.close(destination) }
    fun select(tab: AppTab) { now = now.select(tab) }
    fun goTo(tab: AppTab) { now = now.goTo(tab) }
    fun back() { now = now.back() }
    fun openedFor(requested: AppTab?, drillOnScreen: Boolean) { now = now.openedFor(requested, drillOnScreen) }
    fun startAgain() { now = AppNavigator() }
}

/** Survives rotation, and Android closing the app in the background. */
@Composable
internal fun rememberNavigationState(): NavigationState = rememberSaveable(
    saver = listSaver(save = { it.now.save() }, restore = { NavigationState(AppNavigator.restore(it)) })
) { NavigationState() }

/**
 * Shows the screen at [navigator]'s place. Screens that are open elsewhere keep their scroll position, opened
 * cards and typed text, and the lists they had loaded, so they come back exactly as they were left. All of
 * that goes when a screen is closed.
 */
@Composable
internal fun KeepingPlaces(navigator: AppNavigator, content: @Composable () -> Unit) {
    val saved = rememberSaveableStateHolder()
    val loaded = retainRetainedValuesStoreRegistry()
    val open = remember { OpenPlaces(navigator.places) }
    key(navigator.place) {
        loaded.LocalRetainedValuesStoreProvider(navigator.place) {
            saved.SaveableStateProvider(navigator.place, content)
        }
    }
    SideEffect {
        open.update(navigator.places) { closed ->
            saved.removeState(closed)
            loaded.clearChild(closed)
        }
    }
}

private class OpenPlaces(private var places: Set<String>) {
    fun update(now: Set<String>, onClosed: (String) -> Unit) {
        val closed = places - now
        places = now
        closed.forEach(onClosed)
    }
}
