package com.example.badmintonbuddy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.badmintonbuddy.db.SavedDrillPreset
import com.example.badmintonbuddy.db.SavedTrainingSection
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun SavedItemsScreen(
    onBack: () -> Unit,
    onPresetSelected: () -> Unit,
    onSectionSelected: (SavedTrainingSection) -> Unit
) {
    val repository = DatabaseProvider.repository
    val presets by remember(repository) {
        repository?.observeDrillPresets() ?: flowOf(emptyList<SavedDrillPreset>())
    }.collectAsState(initial = emptyList())
    val sections by remember(repository) {
        repository?.observeSavedTrainingSections() ?: flowOf(emptyList<SavedTrainingSection>())
    }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val footworkViewModel: FootworkViewModel = viewModel(key = "footwork") { FootworkViewModel() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppBackButton(onClick = onBack)
                    Text("Saved items", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Your favourite training sections and reusable drill setups.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Text("SAVED DRILLS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        if (presets.isEmpty()) {
            item { EmptySavedItemCard("No saved drills yet. Save a setup from Footwork.") }
        } else {
            items(presets, key = { "preset-${it.id}" }) { preset ->
                SavedPresetItem(
                    preset = preset,
                    onLoad = {
                        footworkViewModel.loadPreset(preset)
                        onPresetSelected()
                    },
                    onDelete = { scope.launch { repository?.deleteDrillPreset(preset.id) } }
                )
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("FAVOURITE TRAINING", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        if (sections.isEmpty()) {
            item { EmptySavedItemCard("No favourites yet. Bookmark a technique or equipment recommendation.") }
        } else {
            items(sections, key = { "section-${it.sectionId}" }) { section ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).clickable { onSectionSelected(section) },
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(section.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text(section.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(section.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            Text("Tap to open", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            scope.launch { repository?.removeSavedTrainingSection(section.sectionId) }
                        }) {
                            Icon(Icons.Default.Bookmark, contentDescription = "Remove favourite", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPresetItem(
    preset: SavedDrillPreset,
    onLoad: () -> Unit,
    onDelete: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(preset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val goalSummary = when (preset.goalMode) {
                        "TIME" -> "${preset.targetDurationSeconds} seconds"
                        "CONTINUOUS" -> "continuous"
                        else -> "${preset.targetReps} reps"
                    }
                    Text(
                        "${preset.goalMode.lowercase()} • ${preset.totalSets} set(s) • $goalSummary",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete saved drill")
                }
            }
            Button(onClick = onLoad, modifier = Modifier.fillMaxWidth()) { Text("Load drill setup") }
        }
    }
}

@Composable
private fun EmptySavedItemCard(message: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(message, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
