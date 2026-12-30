package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Makes a label + [androidx.compose.material3.Switch] row a single touch target.
 * Pair it with `Switch(onCheckedChange = null)` so the row owns the only click handler;
 * `toggleable` merges the label into one node, so TalkBack reads "<label>, switch, on/off".
 */
fun Modifier.switchRow(
    value: Boolean,
    enabled: Boolean = true,
    onValueChange: (Boolean) -> Unit
): Modifier = this
    .fillMaxWidth()
    .heightIn(min = 48.dp)
    .toggleable(value = value, enabled = enabled, role = Role.Switch, onValueChange = onValueChange)

/** A title with an optional [detail] under it and a switch at the end. The whole row is the touch target. */
@Composable
internal fun LabelledSwitch(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.switchRow(value = checked, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            detail?.let { MutedText(it, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
