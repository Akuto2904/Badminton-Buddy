package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** How fast, how long and how many sets: the settings that change from drill to drill, on one card. */
@Composable
internal fun DrillPlanCard(
    config: DrillConfig,
    onIntervalChange: (Float) -> Unit,
    onGoalModeChange: (DrillGoalMode) -> Unit,
    onRepsChange: (Int) -> Unit,
    onDurationChange: (Int) -> Unit,
    onSetsChange: (Int) -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ValueStepper(
                label = "Time between calls",
                // In tenths of a second, the smallest change offered.
                value = (config.intervalSeconds * 10).roundToInt(),
                range = PACE_TENTHS,
                step = 1,
                common = listOf(10, 12, 15, 20, 25, 30, 40, 50),
                text = { "${formatTenths(it)} s" },
                onChange = { onIntervalChange(it / 10f) }
            )
            paceWarning(config)?.let { WarningText(it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ChoiceRow(
                options = listOf(DrillGoalMode.REPS to "Reps", DrillGoalMode.TIME to "Time", DrillGoalMode.CONTINUOUS to "Endless"),
                selected = config.goalMode,
                onPick = onGoalModeChange
            )
            when (config.goalMode) {
                DrillGoalMode.REPS -> ValueStepper(
                    label = "Reps in each set",
                    value = config.targetReps,
                    range = 5..100,
                    step = 5,
                    common = listOf(10, 15, 20, 30, 50, 100),
                    text = { "$it" },
                    onChange = onRepsChange
                )
                DrillGoalMode.TIME -> ValueStepper(
                    label = "Length of each set",
                    value = config.targetDurationSeconds,
                    range = 15..600,
                    step = 15,
                    common = listOf(30, 60, 120, 180, 300, 600),
                    text = ::formatDuration,
                    onChange = onDurationChange
                )
                DrillGoalMode.CONTINUOUS -> MutedText("Keeps going until you end it.")
            }
            // An endless set never finishes, so there is no second one.
            if (config.goalMode != DrillGoalMode.CONTINUOUS) {
                ValueStepper(
                    label = "Sets",
                    value = config.totalSets,
                    range = 1..10,
                    step = 1,
                    common = listOf(1, 2, 3, 5),
                    text = { "$it" },
                    onChange = onSetsChange
                )
            }
        }
    }
}

private val PACE_TENTHS =
    (DrillSessionController.MIN_INTERVAL_SECONDS * 10).roundToInt()..(DrillSessionController.MAX_INTERVAL_SECONDS * 10).roundToInt()

/** "About 2m 25s, with rests", or null for an endless drill or one that isn't set up. */
internal fun drillLengthText(config: DrillConfig): String? {
    val seconds = DrillTiming.plannedSeconds(config) ?: return null
    val length = if (seconds < 60) "$seconds seconds" else SessionMetrics.formatDuration(seconds)
    return "About $length" + if (config.totalSets > 1) ", with rests" else ""
}
