package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/**
 * The next multiple of [step] above or below [value], inside [range]. A value between two steps (from an
 * older preset or a shared drill) goes to the nearest one in that direction, not a whole step past it.
 */
internal fun steppedValue(value: Int, step: Int, range: IntRange, up: Boolean): Int {
    val next = if (up) (value.floorDiv(step) + 1) * step else ((value + step - 1).floorDiv(step) - 1) * step
    return next.coerceIn(range)
}

/** What a stepper's label and control need side by side, at normal text size, for a label of up to two lines. */
private val STEPPER_ROW = 288.dp

/**
 * "Reps per set   − 20 ▾ +": − and + move by [step], and tapping the value offers the [common] ones, so a
 * big change is two taps. [text] writes a value for the screen, and TalkBack reads each new one. The label
 * goes above the control where there isn't room beside it.
 */
@Composable
internal fun ValueStepper(
    label: String,
    value: Int,
    range: IntRange,
    step: Int,
    common: List<Int>,
    text: (Int) -> String,
    onChange: (Int) -> Unit
) {
    val control = @Composable {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onChange(steppedValue(value, step, range, up = false)) }, enabled = value > range.first) {
                    Icon(Icons.Default.Remove, contentDescription = "Less: $label")
                }
                ValueMenu(label, value, common, text, onChange)
                IconButton(onClick = { onChange(steppedValue(value, step, range, up = true)) }, enabled = value < range.last) {
                    Icon(Icons.Default.Add, contentDescription = "More: $label")
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Room for text, not pixels, as in TileGrid.
        if (maxWidth / LocalDensity.current.fontScale < STEPPER_ROW) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                control()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
                control()
            }
        }
    }
}

@Composable
private fun ValueMenu(label: String, value: Int, common: List<Int>, text: (Int) -> String, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .heightIn(min = 48.dp).widthIn(min = 72.dp)
                .clickable(role = Role.DropdownList, onClickLabel = "choose a common value") { open = true }
                .semantics { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text(value),
                // On the figure itself, or TalkBack stays silent when − and + change it.
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        AppMenu(expanded = open, onDismiss = { open = false }) {
            common.forEach { option ->
                PickMenuItem(text(option), selected = option == value) {
                    open = false
                    onChange(option)
                }
            }
        }
    }
}

/** A menu item that shows a tick while it is the current choice. */
@Composable
internal fun PickMenuItem(label: String, selected: Boolean, onPick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        onClick = onPick,
        trailingIcon = if (selected) { { Icon(Icons.Default.Check, contentDescription = "Selected") } } else null
    )
}

/** What a segment needs besides its label: the padding on both sides, and the tick of the chosen one. */
private val SEGMENT_EXTRAS = 50.dp

/** A few options side by side, one of them chosen. Where they don't fit, they become chips that wrap. */
@Composable
internal fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelLarge
    val widestLabel = remember(options, density, style) {
        with(density) { options.maxOf { (_, label) -> measurer.measure(label, style).size.width }.toDp() }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (widestLabel + SEGMENT_EXTRAS <= maxWidth / options.size) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (option, label) ->
                    SegmentedButton(
                        selected = option == selected,
                        onClick = { onPick(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        } else {
            ChoiceChips(options, selected, onPick)
        }
    }
}

/** One choice out of several as chips that wrap, with a tick on the chosen one so colour isn't the only sign. */
@Composable
internal fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (option, label) ->
            FilterChip(
                selected = option == selected,
                onClick = { onPick(option) },
                label = { Text(label) },
                leadingIcon = if (option == selected) { { Icon(Icons.Default.Check, contentDescription = null) } } else null
            )
        }
    }
}
