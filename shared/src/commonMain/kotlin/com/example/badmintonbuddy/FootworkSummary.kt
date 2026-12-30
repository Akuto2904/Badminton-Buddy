package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/**
 * Takes the drill's place when it ends: one result first ([DrillHeadline]), then the main figures, then
 * the details. It stays until the player leaves it, so a stray touch can't lose it.
 */
@Composable
internal fun DrillSummaryScreen(drill: FinishedDrill, onDone: () -> Unit, onGoAgain: () -> Unit) {
    val tz = UtcOffsetAt.device
    val goalDays by SettingsRepository.weeklyGoalDays.collectAsState()
    // Null until the earlier drills are loaded, so the headline can't change while it is being read.
    val headline by rememberStored(
        null, drill, goalDays, whenClosed = DrillHeadline.of(drill, emptyList(), emptyList(), tz, goalDays)
    ) {
        combine(observeAllDrills(), observeActivityTimes()) { drills, activity ->
            DrillHeadline.of(drill, drills.map(TrainingSessionDetail::from), activity, tz, goalDays)
        }.flowOn(Dispatchers.Default)
    }

    Scaffold(bottomBar = { SummaryButtons(onDone, onGoAgain) }) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { HeadlineCard(headline) { ShareFinishedDrillButton(drill) } }
            item { MainFigures(drill) }
            if (drill.extras.sensorActive) item { DrillDirections(drill) }
            if (drill.reactionExclusion != null || drill.extras.reactions != null) item { DrillReactions(drill) }
            item { FactsCard("Drill", drillFacts(drill)) }
        }
    }
}

@Composable
private fun HeadlineCard(headline: DrillHeadline?, share: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
    ) {
        // Its height and the room for Share are kept, so nothing moves while they load.
        Row(
            Modifier.heightIn(min = 100.dp).padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (headline == null) return@Row
            if (headline.isBest) Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(40.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    headline.title,
                    Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(headline.detail, style = MaterialTheme.typography.bodyLarge)
            }
            Box(Modifier.size(48.dp)) { share() }
        }
    }
}

@Composable
private fun MainFigures(drill: FinishedDrill) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatRow(
                listOf(
                    "${drill.totalReps}" to "Reps",
                    SessionMetrics.formatDuration(drill.extras.activeSeconds) to "Active time"
                )
            )
            drill.extras.speed?.takeIf { it.hasData }?.let {
                StatRow(
                    listOf(
                        formatSpeed(it.averageMs) to "Average speed (est.)",
                        formatSpeed(it.topMs) to "Top speed (est.)"
                    )
                )
            }
        }
    }
}

@Composable
private fun DrillDirections(drill: FinishedDrill) {
    val speed = drill.extras.speed
    DirectionCard(
        figures = SessionMetrics.directionFigures(drill.config.activeDirections, speed?.perDirection.orEmpty()),
        reactions = drill.extras.reactions,
        note = if (speed?.hasData == true) {
            "Estimated by your phone's motion sensor from ${counted(speed.moves, "measured move")} (each move's peak speed)."
        } else {
            "No movement speed was measured. Keep your phone in a pocket or in your hand during drills."
        }
    )
}

/** Reaction times and fakes, or why there are none. */
@Composable
private fun DrillReactions(drill: FinishedDrill) {
    val reactions = drill.extras.reactions
    when {
        drill.reactionExclusion != null -> FactsCard(REACTIONS_TITLE, emptyList(), note = drill.reactionExclusion.message)
        reactions != null -> FactsCard(
            REACTIONS_TITLE,
            reactionFacts(reactions),
            note = (if (reactions.medianMs == null) "Stand still until each call, then move. " else "") + PHONE_PLACEMENT_TIP
        )
    }
}

private fun drillFacts(drill: FinishedDrill): List<Pair<String, String>> {
    val config = drill.config
    val goal = goalText(config.goalMode.displayName, config.targetReps, config.targetDurationSeconds)
    val planned = if (drill.endedEarly) " of ${config.totalSets}" else ""
    return listOfNotNull(
        config.pattern?.let { "Pattern" to it.name },
        "Goal" to if (drill.endedEarly) "$goal, ended early" else goal,
        "Sets" to "${drill.setsPlayed}$planned",
        "Time between calls" to "${formatIntervalSeconds(config.intervalSeconds.toDouble())} s"
    ) + if (drill.extras.sensorActive) {
        listOf(
            "Movements detected" to "${drill.extras.movementPulses}",
            "Movement rate" to SessionMetrics.formatRate(drill.movesPerMinute)
        )
    } else emptyList()
}

@Composable
private fun SummaryButtons(onDone: () -> Unit, onGoAgain: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val size = Modifier.weight(1f).heightIn(min = 56.dp)
        OutlinedButton(onClick = onDone, modifier = size, shape = RoundedCornerShape(16.dp)) { Text("Done") }
        Button(onClick = onGoAgain, modifier = size, shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Replay, contentDescription = null)
            Text("Go again", Modifier.padding(start = 8.dp))
        }
    }
}
