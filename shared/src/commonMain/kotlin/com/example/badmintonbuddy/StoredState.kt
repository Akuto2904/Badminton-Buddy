package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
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
    return remember(repository, *keys) { repository?.query() ?: flowOf(whenClosed) }.collectAsState(initial)
}
