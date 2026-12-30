package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.example.badmintonbuddy.db.DrillHistory
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ProfileScreen(
    onSectionSelected: (String) -> Unit,
    onOpenFootwork: () -> Unit = {}
) {
    val repository = DatabaseProvider.repository
    val playerName by SettingsRepository.playerName.collectAsState()
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val drillHistory by remember(repository) {
        repository?.observeAllDrills() ?: flowOf(emptyList<DrillHistory>())
    }.collectAsState(initial = emptyList())
    val totalSessions by remember(repository) {
        repository?.observeTotalSessions() ?: flowOf(0L)
    }.collectAsState(initial = 0L)
    val lifetimeReps by remember(repository) {
        repository?.observeLifetimeReps() ?: flowOf(0L)
    }.collectAsState(initial = 0L)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PROFILE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
                    Text(
                        "Your training, saved items and app preferences.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("YOUR PROGRESS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$totalSessions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Sessions", style = MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.VerticalDivider(modifier = Modifier.height(48.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$lifetimeReps", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Footwork reps", style = MaterialTheme.typography.bodySmall)
                    }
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
                Text("RECENT ACTIVITY", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                androidx.compose.material3.TextButton(onClick = { onSectionSelected("Training History") }) {
                    Text("View all")
                }
            }
            RecentActivityCard(drillHistory)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("SETTINGS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            ProfileSectionCard(
                title = "Profile & settings",
                subtitle = "Player name, skill level, preferences and app data",
                icon = { Icon(Icons.Default.Person, contentDescription = null) },
                onClick = { onSectionSelected("Settings") }
            )
            }
        }
        item {
            ProfileSectionCard(
                title = "Saved items",
                subtitle = "Load drill presets and revisit favourite guides.",
                icon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                onClick = { onSectionSelected("Saved Bookmarks") }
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
                    onClick = { onSectionSelected("Settings") }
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
                Text(
                    "No completed drills yet. Finish a Footwork session to see it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                entries.take(3).forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider()
                    val elapsed = (currentTimeMillis() - entry.completedAtMillis).coerceAtLeast(0L)
                    val dateLabel = when {
                        elapsed < 24L * 60L * 60L * 1000L -> "Today"
                        elapsed < 48L * 60L * 60L * 1000L -> "Yesterday"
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
                            Text(
                                "$dateLabel • ${entry.totalReps} reps • ${entry.totalSets} set(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun ProfileSettingsScreen(onBack: () -> Unit, onAppDataReset: () -> Unit, onOpenAbout: () -> Unit = {}) {
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val playerName by SettingsRepository.playerName.collectAsState()
    val audioEnabled by SettingsRepository.audioEnabled.collectAsState()
    val remindersEnabled by SettingsRepository.remindersEnabled.collectAsState()
    val darkModeEnabled by SettingsRepository.darkModeEnabled.collectAsState()
    val highContrastEnabled by SettingsRepository.highContrastMode.collectAsState()
    val textScale by SettingsRepository.textScale.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                AppBackButton(onClick = onBack)
                Text(
                    "Settings",
                    Modifier.padding(start = 12.dp),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            SettingsSection("Player Profile", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                OutlinedTextField(
                    value = playerName,
                    onValueChange = SettingsRepository::setPlayerName,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Player name") },
                    singleLine = true
                )
                Text("Skill level", style = MaterialTheme.typography.titleSmall)
                Text("Equipment advice is tailored to your experience.", style = MaterialTheme.typography.bodyMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SettingsRepository.SKILL_LEVELS.forEach { level ->
                        FilterChip(
                            modifier = Modifier.fillMaxWidth(),
                            selected = skillLevel == level,
                            onClick = { SettingsRepository.setSkillLevel(level) },
                            label = { Text(level) }
                        )
                    }
                }
            }
        }
        item {
            SettingsSection("Preferences", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                SettingSwitchRow(
                    "Footwork audio cues",
                    audioEnabled,
                    { SettingsRepository.setAudioEnabled(it) }
                )
                SettingSwitchRow(
                    "Daily practice reminders",
                    remindersEnabled,
                    { SettingsRepository.setRemindersEnabled(it) }
                )
                SettingSwitchRow(
                    "Dark mode",
                    darkModeEnabled,
                    { SettingsRepository.setDarkModeEnabled(it) }
                )
                Text(
                    if (remindersEnabled) {
                        "Daily practice reminders are on. Device notifications must be allowed for delivery."
                    } else {
                        "Turn this on to get a daily nudge to practise."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            SettingsSection("Footwork calls", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                DrillCueSettingsSection()
            }
        }
        item {
            SettingsSection("Accessibility", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                SettingSwitchRow(
                    "High Contrast Mode",
                    highContrastEnabled,
                    { SettingsRepository.setHighContrastMode(it) }
                )
                Text("Large Text", style = MaterialTheme.typography.titleSmall)
                val sizeLabel = "${textScaleLabel(textScale)} (${scaleText(textScale)})"
                Text("Text size: $sizeLabel", style = MaterialTheme.typography.bodyMedium)
                // The whole app rescales live while dragging. A change of LocalDensity resets a
                // component's pointer input (cancelling the drag), so the slider gets a density whose
                // fontScale never changes; it draws no text, so nothing about it looks different.
                val screenDensity = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(screenDensity, fontScale = 1f)) {
                    // Snaps to TEXT_SCALE_STOPS stops (0.2× apart); Material draws a tick mark at each one.
                    Slider(
                        value = textScale,
                        onValueChange = { SettingsRepository.previewTextScale(it) },
                        onValueChangeFinished = { SettingsRepository.setTextScale(SettingsRepository.textScale.value) },
                        valueRange = SettingsStore.MIN_TEXT_SCALE..SettingsStore.MAX_TEXT_SCALE,
                        steps = SettingsStore.TEXT_SCALE_STOPS - 2,
                        modifier = Modifier.semantics { stateDescription = sizeLabel }
                    )
                }
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(scaleText(SettingsStore.MIN_TEXT_SCALE), style = MaterialTheme.typography.labelSmall)
                    Text(scaleText(SettingsStore.MAX_TEXT_SCALE), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item {
            SettingsSection("Backup", { Icon(Icons.Default.Backup, contentDescription = null) }) {
                BackupRestoreSection()
            }
        }
        item {
            SettingsSection("Health Connect", { Icon(Icons.Default.FavoriteBorder, contentDescription = null) }) {
                HealthConnectSection()
            }
        }
        item {
            SettingsSection("App data", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                Text(
                    "Everything is stored on this device (and in your Google backup, if it's on). Resetting erases your history, presets, patterns, " +
                        "bookmarks, form videos and settings.",
                    style = MaterialTheme.typography.bodyMedium
                )
                ResetAppDataRow(onReset = onAppDataReset)
            }
        }
        item {
            SettingsSection("About", { Icon(Icons.Default.Info, contentDescription = null) }) {
                Text(
                    "Version, privacy policy, contact and open-source licences.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = onOpenAbout, modifier = Modifier.fillMaxWidth()) {
                    Text("About Badminton Buddy")
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, icon: @Composable () -> Unit, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Text(title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    androidx.compose.foundation.layout.Row(
        Modifier.switchRow(value = checked, enabled = enabled, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun TrainingHistoryScreen(onBack: () -> Unit, onOpenSession: (Long) -> Unit) {
    val repository = DatabaseProvider.repository
    val drillHistory by remember(repository) {
        repository?.observeAllDrills() ?: flowOf(emptyList<DrillHistory>())
    }.collectAsState(initial = emptyList())
    val totalSessions by remember(repository) {
        repository?.observeTotalSessions() ?: flowOf(0L)
    }.collectAsState(initial = 0L)
    val lifetimeReps by remember(repository) {
        repository?.observeLifetimeReps() ?: flowOf(0L)
    }.collectAsState(initial = 0L)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppBackButton(onClick = onBack)
            Text(
                "Training History",
                Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SavedTrainingHistoryCard(
                    drillHistory = drillHistory,
                    totalSessions = totalSessions,
                    lifetimeReps = lifetimeReps,
                    onOpenSession = onOpenSession
                )
            }
        }
    }
}

@Composable
private fun SavedTrainingHistoryCard(
    drillHistory: List<DrillHistory>,
    totalSessions: Long,
    lifetimeReps: Long,
    onOpenSession: (Long) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Saved Training History",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "$totalSessions",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Sessions", style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "$lifetimeReps",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Total Reps", style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            if (drillHistory.isEmpty()) {
                Text(
                    "No completed drills yet. Finish a Footwork session to log it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Tap a session for its full breakdown.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                drillHistory.forEach { entry ->
                    val roundedPace = formatIntervalSeconds(entry.paceSeconds.toDouble())
                    val speed = SessionMetrics.measuredSpeed(entry.averageSpeedMs)?.let { " • avg ${formatSpeed(it)}" }.orEmpty()
                    OutlinedCard(
                        onClick = { onOpenSession(entry.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    PracticeClipStore.formatDate(entry.completedAtMillis),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "${entry.goalMode} • ${entry.totalSets} Set(s)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${entry.totalReps} reps @ ${roundedPace}s (${entry.zonesCount} zones)$speed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/** One name per slider stop (0.8×, 1.0× … 2.0×); older saved in-between values get the nearest. */
private fun textScaleLabel(scale: Float): String = when {
    scale < 0.9f -> "Smaller"
    scale < 1.1f -> "Standard"
    scale < 1.3f -> "Large"
    scale < 1.5f -> "Larger"
    scale < 1.7f -> "Extra large"
    scale < 1.9f -> "Huge"
    else -> "Largest"
}

/** "0.8×", "1.2×", "2×". */
private fun scaleText(scale: Float): String {
    val tenths = (scale * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}×" else "${tenths / 10}.${tenths % 10}×"
}
