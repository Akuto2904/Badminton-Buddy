package com.example.badmintonbuddy

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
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
