package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The Profile tab: who is playing, all-time figures, and the way to history, saved items and Settings. */
@Composable
fun ProfileScreen(onSectionSelected: (String) -> Unit) {
    val playerName by SettingsRepository.playerName.collectAsState()
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val drills by rememberStored(emptyList()) { observeAllDrills() }
    val sessions by rememberStored(0L) { observeTotalSessions() }
    val reps by rememberStored(0L) { observeLifetimeReps() }
    val matches by rememberStored(emptyList()) { this.matches.observeAll() }
    val setups by rememberStored(emptyList()) { observeDrillPresets() }
    val favourites by rememberStored(emptyList()) { observeSavedTrainingSections() }

    LazyColumn(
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
                    Text(
                        playerName.ifBlank { "Player" },
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    MutedText("$skillLevel player")
                }
            }
        }
        item {
            FiguresCard("YOUR PROGRESS", onOpen = { onSectionSelected(PROGRESS_DESTINATION) }) {
                StatRow(
                    listOf(
                        "$sessions" to if (sessions == 1L) "Drill" else "Drills",
                        "$reps" to if (reps == 1L) "Rep" else "Reps",
                        "${matches.size}" to if (matches.size == 1) "Match" else "Matches"
                    )
                )
                MutedText("All time. Tap for speed trends, corner speeds, streaks and match results.")
            }
        }
        item {
            val links = listOf(
                ProfileLink("Training history", Icons.AutoMirrored.Filled.DirectionsRun, lastDrill(drills.firstOrNull()?.completedAtMillis), TRAINING_HISTORY_DESTINATION),
                ProfileLink("Match history", Icons.Default.Scoreboard, "Scores and head-to-head records", MATCH_HISTORY_DESTINATION),
                ProfileLink("Saved items", Icons.Default.Bookmark, savedItemsSummary(setups.size, favourites.size), SAVED_ITEMS_DESTINATION),
                ProfileLink("Settings", Icons.Default.Settings, "Name, calls, display, reminders and backup", SETTINGS_DESTINATION)
            )
            RowsCard(links) { LinkRow(it.title, it.icon, detail = it.detail) { onSectionSelected(it.destination) } }
        }
    }
}

private class ProfileLink(val title: String, val icon: ImageVector, val detail: String, val destination: String)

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
