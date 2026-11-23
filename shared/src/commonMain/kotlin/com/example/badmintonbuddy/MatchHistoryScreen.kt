package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun MatchHistoryScreen(onBack: () -> Unit, onOpenMatch: (Long) -> Unit) {
    val repository = DatabaseProvider.repository?.matches
    val matches by remember(repository) {
        repository?.observeAll() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val headToHead = remember(matches) { HeadToHead.summarize(matches) }
    var showHeadToHead by rememberSaveable { mutableStateOf(false) }
    var expandedPair by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader(MATCH_HISTORY_DESTINATION, onBack) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showHeadToHead, onClick = { showHeadToHead = false }, label = { Text("Matches (${matches.size})") })
                FilterChip(selected = showHeadToHead, onClick = { showHeadToHead = true }, label = { Text("Head-to-head (${headToHead.size})") })
            }
        }
        if (matches.isEmpty()) {
            item {
                Text(
                    "No matches yet. Matches are saved automatically in Start Match after each completed set.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (!showHeadToHead) {
            items(matches, key = { it.id }) { match -> MatchCard(match) { onOpenMatch(match.id) } }
        } else {
            items(headToHead, key = { "${it.nameX}|${it.nameY}|${it.matchIds.first()}" }) { record ->
                val pairKey = "${record.nameX}|${record.nameY}"
                val expanded = expandedPair == pairKey
                HeadToHeadCard(record, expanded) { expandedPair = if (expanded) null else pairKey }
                if (expanded) {
                    Column(
                        Modifier.padding(start = 12.dp, top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        record.matchIds.mapNotNull { id -> matches.firstOrNull { it.id == id } }.forEach { match ->
                            MatchCard(match) { onOpenMatch(match.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MatchDetailScreen(matchId: Long, onBack: () -> Unit, onOpenScoreboard: () -> Unit) {
    val repository = DatabaseProvider.repository?.matches
    val loading = remember { Any() }
    val state by remember(repository, matchId) {
        repository?.observe(matchId) ?: flowOf(null)
    }.collectAsState(initial = loading)
    val allMatches by remember(repository) {
        repository?.observeAll() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val scoreboard: ScorekeepingViewModel = viewModel(key = "scorekeeping") { ScorekeepingViewModel() }
    val scope = rememberCoroutineScope()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val match = state as? SavedMatch

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ScreenHeader("Match details", onBack) }
        when {
            state === loading -> Unit
            match == null -> item {
                Text("This match is no longer in your history.", style = MaterialTheme.typography.bodyLarge)
            }
            else -> {
                item { MatchCard(match, onClick = null) }
                item { SetBreakdown(match) }
                val record = HeadToHead.summarize(allMatches).firstOrNull { match.id in it.matchIds }
                if (record != null && record.matchesPlayed > 1) {
                    item { HeadToHeadCard(record, expanded = false, onClick = null) }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scoreboard.loadMatch(match, addSet = match.completed)
                            onOpenScoreboard()
                        }) { Text(if (match.completed) "Continue match / Add set" else "Resume match") }
                        OutlinedButton(onClick = { confirmDelete = true }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                item {
                    Text(
                        if (match.completed) {
                            "Adding a set reopens this match on the scoreboard. The new set is added to this record, and the head-to-head updates when it finishes."
                        } else {
                            "Resume to keep scoring this match where it stopped."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (confirmDelete && match != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete match?") },
            text = { Text("This removes the match and its sets from your history and head-to-head records.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        runCatching { repository?.delete(match.id) }
                        onBack()
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppBackButton(onClick = onBack)
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
}

private fun statusLabel(match: SavedMatch): String = when {
    !match.completed -> "IN PROGRESS"
    match.winner == null -> "LEVEL"
    else -> "COMPLETED"
}

@Composable
private fun MatchCard(match: SavedMatch, onClick: (() -> Unit)?) {
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    PracticeClipStore.formatDate(match.updatedAtMillis),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                StatusPill(statusLabel(match), highlighted = !match.completed)
            }
            Text(
                "${match.label(Side.A)}  ${match.setsA} – ${match.setsB}  ${match.label(Side.B)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "${match.config.matchType.label} • to ${match.config.targetPoints}" +
                    (if (match.config.winByTwo) " (win by 2)" else "") + " • " +
                    match.sets.joinToString("  ") { "${it.pointsA}–${it.pointsB}" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            match.winner?.let {
                Text("${match.label(it)} won", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (onClick != null) OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) { content() }
    else Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) { content() }
}

@Composable
private fun StatusPill(text: String, highlighted: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SetBreakdown(match: SavedMatch) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Set-by-set",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(Modifier.fillMaxWidth()) {
                Text("Set", Modifier.weight(0.6f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(match.label(Side.A), Modifier.weight(1.2f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(match.label(Side.B), Modifier.weight(1.2f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
            match.sets.forEachIndexed { index, set ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth()) {
                    Text("${index + 1}", Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${set.pointsA}",
                        Modifier.weight(1.2f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (set.winner == Side.A) FontWeight.ExtraBold else FontWeight.Normal,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "${set.pointsB}",
                        Modifier.weight(1.2f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (set.winner == Side.B) FontWeight.ExtraBold else FontWeight.Normal,
                        textAlign = TextAlign.Center
                    )
                }
            }
            HorizontalDivider()
            Text(
                "Sets ${match.setsA}–${match.setsB} • Points ${match.sets.sumOf { it.pointsA }}–${match.sets.sumOf { it.pointsB }}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun HeadToHeadCard(record: HeadToHeadRecord, expanded: Boolean, onClick: (() -> Unit)?) {
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "${record.nameX} vs ${record.nameY}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Matches ${record.matchesWonX}–${record.matchesWonY}" +
                    (if (record.levelMatches > 0) " • ${record.levelMatches} level" else "") +
                    (if (record.inProgress > 0) " • ${record.inProgress} in progress" else ""),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "Sets ${record.setsWonX}–${record.setsWonY} • Points ${record.pointsX}–${record.pointsY}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Last played ${PracticeClipStore.formatDate(record.lastPlayedMillis)}" +
                    if (onClick != null) (if (expanded) " • Hide matches" else " • Show ${record.matchesPlayed} match(es)") else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
    if (onClick != null) Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) { content() }
    else OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Head-to-head",
            modifier = Modifier.padding(start = 14.dp, top = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        content()
    }
}
