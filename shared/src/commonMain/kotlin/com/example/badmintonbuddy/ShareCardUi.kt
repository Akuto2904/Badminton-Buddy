package com.example.badmintonbuddy

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Opens the phone's share sheet with an image and the same result as text. */
interface CardSharer {
    /** False if the card couldn't be saved or nothing can share it. */
    suspend fun share(image: ImageBitmap, text: String): Boolean
}

/** Null where sharing isn't available (iOS, for now); the Share buttons are hidden then. */
@Composable
expect fun rememberCardSharer(): CardSharer?

/** "Share" for a drill in Training History. */
@Composable
fun ShareDrillButton(session: TrainingSessionDetail) {
    val sharer = rememberCardSharer() ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Share") }
    if (!open) return

    val tz = UtcOffsetAt.device
    val repository = DatabaseProvider.repository
    // Null until loaded, so the card can't be shared before its streak is known.
    val activity by remember(repository) {
        repository?.observeActivityTimes()?.map<List<Long>, List<Long>?> { it } ?: flowOf(emptyList())
    }.collectAsState(initial = null)
    val playerName by SettingsRepository.playerName.collectAsState()
    val name = playerName.trim().takeUnless { it.isEmpty() || it == SettingsStore.DEFAULT_PLAYER_NAME }
    val streak = activity?.let { ShareCards.streakOn(session.completedAtMillis, it, tz) } ?: return
    ShareCardDialog(
        sharer = sharer,
        namesLabel = if (name != null) "Include my name" else null,
        namesByDefault = false,
        card = { includeName -> ShareCards.drill(session, streak, name.takeIf { includeName }, tz) },
        onDismiss = { open = false }
    )
}

/**
 * "Share" for the drill that just finished, shown once its history row is saved. The row is recognised by
 * its reps and active time, so the previous drill is never offered instead.
 */
@Composable
fun ShareFinishedDrillButton(totalReps: Int, activeSeconds: Long) {
    val repository = DatabaseProvider.repository ?: return
    val drills by remember(repository) { repository.observeAllDrills() }.collectAsState(initial = emptyList())
    val latest = drills.firstOrNull()?.let(TrainingSessionDetail::from)
        ?.takeIf { it.totalReps == totalReps && it.activeSeconds == activeSeconds } ?: return
    ShareDrillButton(latest)
}

/** "Share" for a finished match, on the scoreboard and in Match history. */
@Composable
fun ShareMatchButton(
    config: ScoreConfig,
    games: List<FinishedSet>,
    winner: Side?,
    names: PlayerNames,
    playedAtMillis: Long
) {
    val sharer = rememberCardSharer() ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Share") }
    if (!open) return
    ShareCardDialog(
        sharer = sharer,
        namesLabel = if (ShareCards.hasNames(names, config.matchType)) "Include names" else null,
        namesByDefault = true,
        card = { ShareCards.match(config, games, winner, names, playedAtMillis, includeNames = it, UtcOffsetAt.device) },
        onDismiss = { open = false }
    )
}

/** Preview of the card, the names choice (when there are names) and Share. */
@Composable
private fun ShareCardDialog(
    sharer: CardSharer,
    namesLabel: String?,
    namesByDefault: Boolean,
    card: (includeNames: Boolean) -> ShareCard,
    onDismiss: () -> Unit
) {
    var includeNames by rememberSaveable { mutableStateOf(namesByDefault) }
    var sharing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val shown = card(includeNames && namesLabel != null)
    val image = remember(shown, measurer) { ShareCardImage.render(shown, measurer) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share result") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(
                    image,
                    contentDescription = shown.text(),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                )
                if (namesLabel != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = includeNames, role = Role.Checkbox) { includeNames = it },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = includeNames, onCheckedChange = null)
                        Text(namesLabel, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (failed) {
                    Text(
                        "Couldn't share the card. Try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !sharing,
                onClick = {
                    scope.launch {
                        sharing = true
                        failed = !sharer.share(image, shown.text())
                        sharing = false
                        if (!failed) onDismiss()
                    }
                }
            ) { Text("Share") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
