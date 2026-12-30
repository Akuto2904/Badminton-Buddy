package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val RECENT_ROWS = 3

/** The You tab: who is playing, all-time figures, history, saved items, Settings and About. [onOpen] takes a destination. */
@Composable
fun YouScreen(onOpen: (String) -> Unit) {
    val playerName by SettingsRepository.playerName.collectAsState()
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val drills by rememberStored(emptyList()) { observeAllDrills() }
    val sessions by rememberStored(0L) { observeTotalSessions() }
    val reps by rememberStored(0L) { observeLifetimeReps() }
    val matches by rememberStored(emptyList()) { this.matches.observeAll() }
    val setups by rememberStored(emptyList()) { observeDrillPresets() }
    val favourites by rememberStored(emptyList()) { observeSavedTrainingSections() }
    val played by rememberStored(emptyList()) { plans.observePlayed() }
    val recent = remember(drills, matches, played) { RecentActivity.merge(drills, matches, RECENT_ROWS, played) }
    val list = rememberLazyListState()
    ScrollToTopOnReselect(list)

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.padding(12.dp).size(32.dp))
                }
                Column(Modifier.weight(1f)) {
                    TabTitle(playerName.ifBlank { "Player" })
                    MutedText("$skillLevel player")
                }
            }
        }
        item {
            FiguresCard("YOUR PROGRESS", onOpen = { onOpen(PROGRESS_DESTINATION) }) {
                StatRow(
                    listOf(
                        "$sessions" to if (sessions == 1L) "Session" else "Sessions",
                        "$reps" to if (reps == 1L) "Rep" else "Reps",
                        "${matches.size}" to if (matches.size == 1) "Match" else "Matches"
                    )
                )
                MutedText("All time. Tap for speed trends, corner speeds, streaks and match results.")
            }
        }
        item {
            val links = listOf(
                YouLink("Training history", Icons.AutoMirrored.Filled.DirectionsRun, lastDrill(drills.firstOrNull()?.completedAtMillis), TRAINING_HISTORY_DESTINATION),
                YouLink("Saved items", Icons.Default.Bookmark, savedItemsSummary(setups.size, favourites.size), SAVED_ITEMS_DESTINATION),
                YouLink("Settings", Icons.Default.Settings, "Name, calls, display, reminders and backup", SETTINGS_DESTINATION),
                YouLink("About", Icons.Default.Info, "Version, privacy policy, contact and licences", ABOUT_DESTINATION)
            )
            RowsCard(links) { LinkRow(it.title, it.icon, detail = it.detail) { onOpen(it.destination) } }
        }
        item { RecentActivitySection(recent, onOpen) }
    }
}

private class YouLink(val title: String, val icon: ImageVector, val detail: String, val destination: String)

/** The latest drills and matches in one card. Each row opens its breakdown. */
@Composable
private fun RecentActivitySection(entries: List<RecentActivity>, onOpen: (String) -> Unit) {
    val today = LocalDays.epochDay(currentTimeMillis(), UtcOffsetAt.device)
    fun day(entry: RecentActivity) = LocalDays.friendlyDay(LocalDays.epochDay(entry.timestampMillis, UtcOffsetAt.device), today)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("RECENT ACTIVITY", Modifier.semantics { heading() })
        if (entries.isEmpty()) {
            MutedText("Finish a drill or score a match and it will appear here.")
        } else {
            RowsCard(entries) { entry ->
                when (entry) {
                    is RecentActivity.Drill -> LinkRow(
                        title = RecentActivity.drillTitle(entry.session),
                        icon = Icons.AutoMirrored.Filled.DirectionsRun,
                        detail = "${day(entry)} • ${RecentActivity.drillDetail(entry.session)}",
                        onClick = { onOpen(trainingSessionDestination(entry.session.id)) }
                    )
                    is RecentActivity.Plan -> LinkRow(
                        title = entry.workout.played.title,
                        icon = Icons.AutoMirrored.Filled.DirectionsRun,
                        detail = "${day(entry)} • ${RecentActivity.planDetail(entry.workout)}",
                        onClick = { onOpen(planWorkoutDestination(entry.workout.played.log.id)) }
                    )
                    is RecentActivity.Match -> LinkRow(
                        title = RecentActivity.matchTitle(entry.match),
                        icon = Icons.Default.Scoreboard,
                        detail = "${day(entry)} • ${RecentActivity.matchDetail(entry.match)}",
                        onClick = { onOpen(matchDestination(entry.match.id)) }
                    )
                }
            }
        }
    }
}


private fun lastDrill(completedAtMillis: Long?): String {
    if (completedAtMillis == null) return "No drills yet"
    val tz = UtcOffsetAt.device
    return "Last drill: " + LocalDays.friendlyDay(LocalDays.epochDay(completedAtMillis, tz), LocalDays.epochDay(currentTimeMillis(), tz))
}

/** "2 drill setups, 1 favourite". */
internal fun savedItemsSummary(setups: Int, favourites: Int): String = listOfNotNull(
    counted(setups, "drill setup").takeIf { setups > 0 },
    counted(favourites, "favourite").takeIf { favourites > 0 }
).joinToString(", ").ifEmpty { "Nothing saved yet" }
