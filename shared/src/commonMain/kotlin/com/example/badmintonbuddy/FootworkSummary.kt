package com.example.badmintonbuddy

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Live readout of the accelerometer: estimated current movement speed plus a pulse dot that briefly
 * swells on each detected movement burst.
 */
@Composable
internal fun MovementPulseIndicator(pulses: Int, isResting: Boolean, currentSpeedMs: Float) {
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(pulses) {
        if (pulses > 0) {
            flash = true
            delay(150L)
            flash = false
        }
    }
    val dotScale by animateFloatAsState(
        targetValue = if (flash) 1.6f else 1f,
        animationSpec = tween(durationMillis = 120)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                val moves = counted(pulses, "movement")
                contentDescription = if (isResting) "Movement sensor paused during rest, $moves detected"
                else "Current speed ${formatSpeed(currentSpeedMs)}, $moves detected"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .scale(dotScale)
                .clip(CircleShape)
                .background(
                    if (isResting) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                )
        )
        MutedText(
            text = (if (isResting) "Movement sensor paused during rest" else "Movement sensor") + " • ${counted(pulses, "move")}",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium
        )
        if (!isResting) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatSpeed(currentSpeedMs),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                MutedText(
                    "Speed now (est.)",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/** Completion-dialog section: overall average/top speed with an expandable per-direction table. */
@Composable
internal fun SpeedSummarySection(summary: MovementSpeedSummary?, reactions: ReactionSummary?, directions: Set<CourtDirection>) {
    var showDirections by rememberSaveable { mutableStateOf(false) }
    if (summary == null || !summary.hasData) {
        MutedText(
            "No movement speed was measured. Keep your phone in a pocket or in your hand during drills.",
            style = MaterialTheme.typography.bodySmall
        )
        if (summary == null) return
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SpeedStat(formatSpeed(summary.averageMs), "Average speed")
            SpeedStat(formatSpeed(summary.topMs), "Top speed")
        }
        MutedText(
            "Estimated by your phone's motion sensor from ${counted(summary.moves, "measured move")} (each move's peak speed).",
            style = MaterialTheme.typography.bodySmall
        )
    }
    TextButton(onClick = { showDirections = !showDirections }) {
        Text(if (showDirections) "Hide figures by direction" else "View figures by direction")
    }
    if (showDirections) {
        val naming = cornerNaming()
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Direction", Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Moves", Modifier.weight(0.8f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Avg", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Top", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            if (reactions != null) {
                Text("React", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        SessionMetrics.directionFigures(directions, summary.perDirection).forEach { row ->
            val reaction = reactions?.medianFor(row.direction)?.let(::formatReaction)
            Row(
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = "${naming.name(row.direction)}: ${counted(row.moves, "move")}, " +
                        "average ${formatSpeed(row.averageMs)}, top ${formatSpeed(row.topMs)}" +
                        if (reactions != null) ", reaction ${reaction ?: "not measured"}" else ""
                }
            ) {
                Text(naming.name(row.direction), Modifier.weight(1.4f), style = MaterialTheme.typography.bodySmall)
                Text("${row.moves}", Modifier.weight(0.8f), style = MaterialTheme.typography.bodySmall)
                Text(formatSpeed(row.averageMs), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(
                    formatSpeed(row.topMs),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (row.moves > 0 && row.topMs == summary.topMs) FontWeight.Bold else FontWeight.Normal
                )
                if (reactions != null) {
                    Text(reaction ?: "–", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Completion-dialog section: reaction time and fakes, or why there is none. */
@Composable
internal fun ReactionSummarySection(summary: ReactionSummary?, exclusion: ReactionExclusion?) {
    val note = MaterialTheme.typography.bodySmall
    val noteColor = MaterialTheme.colorScheme.onSurfaceVariant
    if (exclusion != null) {
        Text(exclusion.message, style = note, color = noteColor)
        return
    }
    if (summary == null) return
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    val median = summary.medianMs
    if (median == null) {
        Text(
            "No reaction time was measured. Stand still until each call, then move. $PHONE_PLACEMENT_TIP",
            style = note,
            color = noteColor
        )
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SpeedStat(formatReaction(median), "Reaction time")
            summary.bestMs?.let { SpeedStat(formatReaction(it), "Best") }
        }
        Text(
            "Estimated from ${summary.valid} measured reactions (the middle one). " +
                "Started too early: ${summary.anticipated}. Missed: ${summary.missed}. $PHONE_PLACEMENT_TIP",
            style = note,
            color = noteColor
        )
    }
    fakeCueResult(summary)?.let { Text(it) }
}

@Composable
private fun SpeedStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        MutedText(label, style = MaterialTheme.typography.labelSmall)
    }
}
