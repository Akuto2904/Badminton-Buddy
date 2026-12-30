package com.example.badmintonbuddy

import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory

/** The Profile tab: totals, recent drills, and links to Settings, saved items and history. */
@Composable
fun ProfileScreen(
    onSectionSelected: (String) -> Unit,
    onOpenFootwork: () -> Unit = {}
) {
    val playerName by SettingsRepository.playerName.collectAsState()
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val drillHistory by rememberStored(emptyList()) { observeAllDrills() }
    val totalSessions by rememberStored(0L) { observeTotalSessions() }
    val lifetimeReps by rememberStored(0L) { observeLifetimeReps() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("PROFILE", color = MaterialTheme.colorScheme.primary)
                Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(58.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(playerName.ifBlank { "Player" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "$skillLevel player",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    MutedText(
                        "Your training, saved items and app preferences."
                    )
                }
            }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("YOUR PROGRESS")
                Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatColumn("$totalSessions", "Sessions")
                    VerticalDivider(modifier = Modifier.height(48.dp))
                    StatColumn("$lifetimeReps", "Footwork reps")
                }
            }
            ProfileSectionCard(
                title = "Your progress",
                subtitle = "Speed trends, weakest corner, streaks and match results",
                icon = { Icon(Icons.Default.Insights, contentDescription = null) },
                onClick = { onSectionSelected(PROGRESS_DESTINATION) }
            )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel("RECENT ACTIVITY")
                TextButton(onClick = { onSectionSelected(TRAINING_HISTORY_DESTINATION) }) {
                    Text("View all")
                }
            }
            RecentActivityCard(drillHistory)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("SETTINGS")
            ProfileSectionCard(
                title = "Profile & settings",
                subtitle = "Player name, skill level, preferences and app data",
                icon = { Icon(Icons.Default.Person, contentDescription = null) },
                onClick = { onSectionSelected(SETTINGS_DESTINATION) }
            )
            }
        }
        item {
            ProfileSectionCard(
                title = "Saved items",
                subtitle = "Load drill presets and revisit favourite guides.",
                icon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                onClick = { onSectionSelected(SAVED_ITEMS_DESTINATION) }
            )
        }
        item {
            ProfileSectionCard(
                title = "Match history",
                subtitle = "Past matches, set scores and head-to-head records.",
                icon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                onClick = { onSectionSelected(MATCH_HISTORY_DESTINATION) }
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileSectionCard(
                    title = "Practice reminders & app settings",
                    subtitle = "Audio, accessibility, theme and daily reminders.",
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    onClick = { onSectionSelected(SETTINGS_DESTINATION) }
                )
            }
        }
        item {
            Button(onClick = onOpenFootwork, modifier = Modifier.fillMaxWidth()) {
                Text("Start a footwork session")
            }
        }
    }
}

@Composable
private fun RecentActivityCard(entries: List<DrillHistory>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (entries.isEmpty()) {
                MutedText(
                    "No completed drills yet. Finish a Footwork session to see it here."
                )
            } else {
                entries.take(3).forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider()
                    val elapsed = (currentTimeMillis() - entry.completedAtMillis).coerceAtLeast(0L)
                    val dateLabel = when {
                        elapsed < LocalDays.DAY_MILLIS -> "Today"
                        elapsed < 2 * LocalDays.DAY_MILLIS -> "Yesterday"
                        else -> "Earlier"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                "${entry.goalMode} footwork",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            MutedText(
                                "$dateLabel • ${entry.totalReps} reps • ${entry.totalSets} set(s)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSectionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
