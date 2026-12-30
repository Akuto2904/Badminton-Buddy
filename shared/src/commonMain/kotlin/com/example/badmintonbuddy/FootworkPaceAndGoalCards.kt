package com.example.badmintonbuddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private fun formatVarianceSeconds(seconds: Float): String {
    val centiseconds = (seconds * 100f).toInt().coerceAtLeast(0)
    return "${centiseconds / 100}.${(centiseconds % 100).toString().padStart(2, '0')}"
}

/**
 * Dedicated card to adjust the time between direction changes (cadence).
 * Fully functional both when stopped and on-the-fly during active drilling.
 */
@Composable
internal fun ChangeIntervalCard(
    intervalSeconds: Float,
    onIntervalChange: (Float) -> Unit,
    varianceEnabled: Boolean,
    onVarianceToggle: (Boolean) -> Unit,
    varianceSeconds: Float,
    onVarianceSecondsChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // --- BASE PACE SETTINGS ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The title takes the leftover width and wraps; the value badge never breaks.
                Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Time Between Changes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "${formatIntervalSeconds(intervalSeconds.toDouble())} s",
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            SliderStepper(
                value = intervalSeconds,
                onValueChange = onIntervalChange,
                range = DrillSessionController.MIN_INTERVAL_SECONDS..DrillSessionController.MAX_INTERVAL_SECONDS,
                step = 0.1f,
                what = "interval"
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // --- MOVEMENT VARIANCE SETTINGS ---
            Row(
                modifier = Modifier.switchRow(value = varianceEnabled, onValueChange = onVarianceToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Random Timing Variance",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    MutedText(
                        text = "Adds random unpredictability to pace",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = varianceEnabled,
                    onCheckedChange = null
                )
            }

            AnimatedVisibility(visible = varianceEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Variance Window:",
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = "0 to ${formatVarianceSeconds(varianceSeconds)} s",
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    SliderStepper(
                        value = varianceSeconds,
                        onValueChange = onVarianceSecondsChange,
                        range = DrillTiming.MIN_MOVEMENT_VARIANCE_SECONDS..DrillTiming.MAX_MOVEMENT_VARIANCE_SECONDS,
                        step = 0.05f,
                        what = "variance",
                        steps = 8 // Snaps to 0.05 s between the ends.
                    )
                }
            }
        }
    }
}

/**
 * Card for configuring training goals: Rep Limit (e.g. 20 reps),
 * Time Limit (e.g. 2 minutes), or Endless, across multiple sets.
 */
@Composable
internal fun TrainingGoalCard(
    isDrillActive: Boolean,
    config: DrillConfig,
    onGoalModeChange: (DrillGoalMode) -> Unit,
    onTargetRepsChange: (Int) -> Unit,
    onTargetDurationChange: (Int) -> Unit,
    onTotalSetsChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Training Goal & Sets",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Goal Mode Selector: Reps vs Time vs Endless
            QuickPickRow(
                options = DrillGoalMode.entries.map { it to it.displayName },
                selected = config.goalMode,
                enabled = !isDrillActive,
                onPick = onGoalModeChange
            )

            HorizontalDivider()

            // Option 1: Rep Limit (e.g. 20 reps)
            if (config.goalMode == DrillGoalMode.REPS) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberStepper(
                        label = "Reps per Set:",
                        value = config.targetReps,
                        valueText = "${config.targetReps} reps",
                        range = 5..100,
                        step = 5,
                        what = "reps",
                        enabled = !isDrillActive,
                        onValueChange = onTargetRepsChange
                    )

                    // Quick rep presets
                    QuickPickRow(
                        options = listOf(10, 15, 20, 30, 50).map { it to "$it" },
                        selected = config.targetReps,
                        enabled = !isDrillActive,
                        onPick = onTargetRepsChange
                    )
                }
            }

            // Option 2: Time Limit (e.g. 2 minutes)
            if (config.goalMode == DrillGoalMode.TIME) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberStepper(
                        label = "Duration per Set:",
                        value = config.targetDurationSeconds,
                        valueText = formatDuration(config.targetDurationSeconds),
                        range = 15..600,
                        step = 15,
                        what = "time",
                        enabled = !isDrillActive,
                        onValueChange = onTargetDurationChange
                    )

                    // Quick time presets
                    QuickPickRow(
                        options = listOf(30 to "30s", 60 to "1m", 120 to "2m", 180 to "3m", 300 to "5m"),
                        selected = config.targetDurationSeconds,
                        enabled = !isDrillActive,
                        onPick = onTargetDurationChange
                    )
                }
            }

            HorizontalDivider()

            // Number of Sets Configuration
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberStepper(
                    label = "Number of Sets:",
                    value = config.totalSets,
                    valueText = "${config.totalSets} set(s)",
                    range = 1..10,
                    step = 1,
                    what = "sets",
                    enabled = !isDrillActive,
                    onValueChange = onTotalSetsChange
                )

                // Quick set presets
                QuickPickRow(
                    options = listOf(1, 2, 3, 5).map { it to "$it ${if (it == 1) "Set" else "Sets"}" },
                    selected = config.totalSets,
                    enabled = !isDrillActive,
                    onPick = onTotalSetsChange
                )
            }
        }
    }
}
