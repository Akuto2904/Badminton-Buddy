package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Reads a live query from the app's database in a screen, for example
 * `val presets by rememberStored(emptyList()) { observeDrillPresets() }`.
 *
 * The value is [initial] until the first result arrives, then follows every change. Pass whatever the
 * [query] depends on (an id, a date range) as [keys], so it runs again when they change.
 * [whenClosed] is used when there is no database, which only happens in previews and tests.
 */
@Composable
internal fun <T> rememberStored(
    initial: T,
    vararg keys: Any?,
    whenClosed: T = initial,
    query: DrillHistoryRepository.() -> Flow<T>
): State<T> {
    val repository = DatabaseProvider.repository
    return produceRetained(initial, repository, *keys) {
        (repository?.query() ?: flowOf(whenClosed)).collect { value = it }
    }
}

/**
 * Like Compose's `produceState`, but the last value is still there when the player returns from another tab.
 * A list that had to load again would be short for a moment, and lose its scroll position.
 */
@Composable
internal fun <T> produceRetained(initial: T, vararg keys: Any?, producer: suspend MutableState<T>.() -> Unit): State<T> {
    val result = retain { mutableStateOf(initial) }
    LaunchedEffect(*keys) { result.producer() }
    return result
}
