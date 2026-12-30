package com.example.badmintonbuddy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A step description and, when known, how far along it is (0..1). */
data class BackupProgress(val step: String, val fraction: Float? = null) {
    val label: String get() = fraction?.let { "$step — ${(it * 100).toInt().coerceIn(0, 100)}%" } ?: step
}

/** Tells screens with their own cached state (e.g. the clip list) that a restore replaced data. */
object AppDataEvents {
    private val _restores = MutableStateFlow(0)
    val restores: StateFlow<Int> = _restores.asStateFlow()
    fun notifyRestored() = _restores.update { it + 1 }
}

/** The Settings "Backup" section. Android: automatic-backup note plus optional form-video export; iOS: a note. */
@Composable
expect fun BackupRestoreSection()

/** A whole-row tap target: title and subtitle are part of the button, and TalkBack reads them as one. */
@Composable
fun BackupActionRow(title: String, subtitle: String?, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = title, onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

/** Text announced by TalkBack whenever it changes. */
@Composable
fun BackupStatusText(text: String, isError: Boolean = false) {
    Text(
        text,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String, visible: Boolean, onToggle: () -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = onToggle) {
                Icon(
                    if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password"
                )
            }
        }
    )
}

/**
 * Asks for the backup password. With [creating] it is entered twice and must be at least
 * [BackupCrypto.MIN_PASSWORD_LENGTH] characters, with a clear warning that it can't be recovered.
 */
@Composable
fun BackupPasswordDialog(
    creating: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (creating) "Choose a backup password" else "Enter the backup password") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (creating) {
                    Text(
                        "The backup is encrypted with this password so it can be restored on any phone. " +
                            "If you forget it, the backup can't be recovered — there is no reset.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                PasswordField(password, { password = it; problem = null }, "Password", visible) { visible = !visible }
                if (creating) {
                    PasswordField(confirmation, { confirmation = it; problem = null }, "Enter it again", visible) { visible = !visible }
                    Text("At least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters.", style = MaterialTheme.typography.bodySmall)
                }
                (problem ?: error)?.let { BackupStatusText(it, isError = true) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val issue = if (creating) BackupCrypto.passwordProblem(password, confirmation)
                else if (password.isEmpty()) "Enter the password." else null
                if (issue != null) problem = issue else onConfirm(password)
            }) { Text(if (creating) "Continue" else "Unlock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Non-dismissable progress with an optional Cancel button; the label is a live region. */
@Composable
fun BackupProgressDialog(title: String, progress: BackupProgress, onCancel: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val fraction = progress.fraction
                if (fraction != null) {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                BackupStatusText(progress.label)
            }
        },
        confirmButton = {},
        dismissButton = { onCancel?.let { TextButton(onClick = it) { Text("Cancel") } } }
    )
}
