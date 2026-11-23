package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Change-password and delete-account actions for the signed-in account. */
@Composable
fun AccountManagementRows(onAccountDeleted: () -> Unit) {
    var showChangePassword by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    OutlinedButton(onClick = { status = null; showChangePassword = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Change password")
    }
    OutlinedButton(
        onClick = { status = null; showDelete = true },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
    ) {
        Text("Delete account")
    }
    status?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    if (showChangePassword) {
        ChangePasswordDialog(
            onDismiss = { showChangePassword = false },
            onChanged = {
                showChangePassword = false
                status = it
            }
        )
    }
    if (showDelete) {
        DeleteAccountDialog(
            onDismiss = { showDelete = false },
            onDeleted = {
                showDelete = false
                onAccountDeleted()
            }
        )
    }
}

@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit, onChanged: (String?) -> Unit) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        // System Back / outside tap dismisses unless a check is running.
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Change password") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordField("Current password", current, !busy) { current = it; error = null }
                PasswordField("New password", next, !busy) { next = it; error = null }
                PasswordField("Confirm new password", confirm, !busy) { confirm = it; error = null }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && current.isNotEmpty() && next.isNotEmpty(),
                onClick = {
                    if (next != confirm) {
                        error = "The new passwords do not match."
                        return@TextButton
                    }
                    scope.launch {
                        busy = true
                        val result = LocalAuthRepository.changePassword(current, next)
                        busy = false
                        if (result.success) onChanged(result.message) else error = result.message
                    }
                }
            ) { Text(if (busy) "Checking…" else "Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}

@Composable
private fun DeleteAccountDialog(onDismiss: () -> Unit, onDeleted: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Delete this account?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "This permanently removes this account's sign-in, history, bookmarks, presets, form videos and settings " +
                        "from this device and signs you out. " +
                        "Other accounts on this device are not affected. This can't be undone.",
                    style = MaterialTheme.typography.bodyMedium
                )
                PasswordField("Enter your password to confirm", password, !busy) { password = it; error = null }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && password.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                onClick = {
                    scope.launch {
                        busy = true
                        // Erase all of this account's data (database, clips, settings) before its
                        // credentials are removed.
                        val result = LocalAuthRepository.deleteAccount(password) { email ->
                            DatabaseProvider.repository?.deleteAccountData(email)
                            PracticeClipStore.deleteAllFor(email)
                            SettingsRepository.deleteAccountSettings(email)
                        }
                        busy = false
                        if (result.success) onDeleted() else error = result.message
                    }
                }
            ) { Text(if (busy) "Deleting…" else "Delete account") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}

@Composable
private fun PasswordField(label: String, value: String, enabled: Boolean, onValueChange: (String) -> Unit) {
    PasswordTextField(label = label, value = value, enabled = enabled, onValueChange = onValueChange)
}

/** Password input with an accessible show/hide toggle; used on sign-in, sign-up and change-password. */
@Composable
internal fun PasswordTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }, enabled = enabled) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password"
                )
            }
        }
    )
}
