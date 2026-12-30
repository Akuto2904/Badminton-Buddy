package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A −/+ button. [description] is what TalkBack says, e.g. "Decrease reps". */
@Composable
private fun StepButton(increase: Boolean, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(if (increase) Icons.Default.Add else Icons.Default.Remove, contentDescription = description)
    }
}

/**
 * A slider between − and + buttons. The buttons move by [step] and stay inside [range]; [what] completes
 * their TalkBack labels ("Decrease interval"). [steps] is the slider's own number of stops, as in
 * [Slider]. With [stopAtEnds] a button is disabled once it can't go further.
 */
@Composable
internal fun SliderStepper(
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    what: String = "",
    steps: Int = 0,
    enabled: Boolean = true,
    stopAtEnds: Boolean = false
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton(false, "Decrease $what".trim(), enabled && !(stopAtEnds && value <= range.start)) {
            onValueChange((value - step).coerceAtLeast(range.start))
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.weight(1f),
            enabled = enabled
        )
        StepButton(true, "Increase $what".trim(), enabled && !(stopAtEnds && value >= range.endInclusive)) {
            onValueChange((value + step).coerceAtMost(range.endInclusive))
        }
    }
}

/**
 * "Reps per Set:  −  20 reps  +": a label, then a whole number between − and + buttons that move by
 * [step] and are disabled at the ends of [range]. [what] completes their TalkBack labels.
 */
@Composable
internal fun NumberStepper(
    label: String,
    value: Int,
    valueText: String,
    range: IntRange,
    step: Int,
    what: String,
    enabled: Boolean,
    onValueChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton(false, "Decrease $what", enabled && value > range.first) {
                onValueChange((value - step).coerceAtLeast(range.first))
            }
            Text(
                valueText,
                Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            StepButton(true, "Increase $what", enabled && value < range.last) {
                onValueChange((value + step).coerceAtMost(range.last))
            }
        }
    }
}

/** One row of equal-width chips offering common values; [options] pairs each value with its label. */
@Composable
internal fun <T> QuickPickRow(options: List<Pair<T, String>>, selected: T, enabled: Boolean, onPick: (T) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (option, label) ->
            FilterChip(
                selected = selected == option,
                onClick = { onPick(option) },
                enabled = enabled,
                label = { Text(label) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
