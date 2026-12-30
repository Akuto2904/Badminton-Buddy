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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

/** "Share" for a drill in Training History, or another [button] that opens the same card. */
@Composable
fun ShareDrillButton(
    session: TrainingSessionDetail,
    button: @Composable (onClick: () -> Unit) -> Unit = { OutlinedButton(onClick = it) { Text("Share") } }
) = ShareTrainingButton(session.completedAtMillis, button) { streak, name, tz -> ShareCards.drill(session, streak, name, tz) }

/** The same for a training plan session, as one result. */
@Composable
internal fun SharePlanWorkoutButton(workout: PlanWorkout, button: @Composable (onClick: () -> Unit) -> Unit) =
    ShareTrainingButton(workout.played.log.finishedAtMillis, button) { streak, name, tz -> ShareCards.planWorkout(workout, streak, name, tz) }

@Composable
private fun ShareTrainingButton(
    finishedAtMillis: Long,
    button: @Composable (onClick: () -> Unit) -> Unit,
    card: (streakDays: Int, playerName: String?, tz: UtcOffsetAt) -> ShareCard
) {
    val sharer = rememberCardSharer() ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    button { open = true }
    if (!open) return

    val tz = UtcOffsetAt.device
    // Null until loaded, so the card can't be shared before its streak is known.
    val activity by rememberStored(null, whenClosed = emptyList()) { observeActivityTimes().map<List<Long>, List<Long>?> { it } }
    val playerName by SettingsRepository.playerName.collectAsState()
    val name = playerName.trim().takeUnless { it.isEmpty() || it == SettingsStore.DEFAULT_PLAYER_NAME }
    val streak = activity?.let { ShareCards.streakOn(finishedAtMillis, it, tz) } ?: return
    ShareCardDialog(
        sharer = sharer,
        namesLabel = if (name != null) "Include my name" else null,
        namesByDefault = false,
        card = { includeName -> card(streak, name.takeIf { includeName }, tz) },
        onDismiss = { open = false }
    )
}

/** Share icon for a training plan session. */
@Composable
internal fun SharePlanWorkoutIcon(logId: Long) {
    val workout by rememberStored<PlanWorkout?>(null, logId) { observePlanWorkout(logId) }
    workout?.let { SharePlanWorkoutButton(it) { onClick -> ShareIconButton(onClick) } }
}

@Composable
private fun ShareIconButton(onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.Default.Share, contentDescription = "Share") }

/** Share icon for the drill that just finished, shown once its history row is saved. */
@Composable
fun ShareFinishedDrillButton(drill: FinishedDrill) {
    val drills by rememberStored(emptyList()) { observeAllDrills() }
    val row = drills.firstOrNull { it.completedAtMillis == drill.finishedAtMillis } ?: return
    ShareDrillButton(TrainingSessionDetail.from(row)) { onClick -> ShareIconButton(onClick) }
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
