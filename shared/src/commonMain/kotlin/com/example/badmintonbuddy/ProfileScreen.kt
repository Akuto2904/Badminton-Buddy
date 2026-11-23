package com.example.badmintonbuddy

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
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
                title = "Account details",
                subtitle = "Player name and skill level",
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
fun ProfileSettingsScreen(onBack: () -> Unit, onLogout: () -> Unit) {
    val currentUser by LocalAuthRepository.currentUser.collectAsState()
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
                Text(
                    "Signed in as ${currentUser?.email.orEmpty()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
                    Text("Log out / switch account")
                }
                BiometricSettingRow(signedIn = currentUser != null)
                // Deletion signs out inside the repository; onLogout also resets navigation.
                AccountManagementRows(onAccountDeleted = onLogout)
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
            SettingsSection("Accessibility", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                SettingSwitchRow(
                    "High Contrast Mode",
                    highContrastEnabled,
                    { SettingsRepository.setHighContrastMode(it) }
                )
                Text("Large Text", style = MaterialTheme.typography.titleSmall)
                Text("Text size: ${textScaleLabel(textScale)}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = textScale,
                    onValueChange = { SettingsRepository.setTextScale(it) },
                    valueRange = 0.85f..1.4f
                )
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
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange, enabled = enabled)
    }
}

/** Opt-in biometric sign-in. Turning it on first confirms with the biometric prompt. */
@Composable
private fun BiometricSettingRow(signedIn: Boolean) {
    val enabled by LocalAuthRepository.biometricEnabled.collectAsState()
    val availability = remember { BiometricAuthenticator.availability() }
    var message by remember { mutableStateOf<String?>(null) }
    SettingSwitchRow(
        title = "Sign in with fingerprint or face",
        checked = enabled,
        enabled = enabled || BiometricLoginPolicy.canEnable(signedIn, availability),
        onCheckedChange = { turnOn ->
            message = null
            if (!turnOn) {
                message = LocalAuthRepository.setBiometricEnabled(false).message
            } else {
                BiometricAuthenticator.authenticate("Turn on biometric sign-in", "Confirm it's you") { result ->
                    message = when (result) {
                        BiometricResult.Success -> LocalAuthRepository.setBiometricEnabled(true).message
                        BiometricResult.Cancelled -> null
                        is BiometricResult.Failed -> result.message
                    }
                }
            }
        }
    )
    Text(
        message ?: BiometricLoginPolicy.settingsDescription(availability, enabled),
        style = MaterialTheme.typography.bodySmall,
        color = if (message != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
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
                    val roundedPace = ((entry.paceSeconds * 10).toInt() / 10.0)
                    val speed = entry.averageSpeedMs?.let { " • avg ${formatSpeed(it.toFloat())}" }.orEmpty()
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

private fun textScaleLabel(scale: Float): String = when {
    scale < 0.96f -> "Smaller"
    scale < 1.08f -> "Standard"
    scale < 1.25f -> "Large"
    else -> "Extra large"
}
