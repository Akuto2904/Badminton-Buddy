package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun WelcomeAuthScreen() {
    val savedAccounts by LocalAuthRepository.accounts.collectAsState()
    var createAccount by rememberSaveable { mutableStateOf(!LocalAuthRepository.hasAccount) }
    var email by rememberSaveable { mutableStateOf(LocalAuthRepository.savedEmail.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordConfirmation by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val biometricAvailability = remember { BiometricAuthenticator.availability() }
    // Biometrics only ever sign in the selected saved account, and only if it opted in.
    val selectedAccount = savedAccounts.firstOrNull { it.email == email.trim().lowercase() }
    val showBiometric = BiometricLoginPolicy.showSignInButton(
        hasAccount = selectedAccount != null,
        biometricEnabled = selectedAccount?.biometricEnabled == true,
        availability = biometricAvailability,
        creatingAccount = createAccount
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "BADMINTON BUDDY",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))
        Text(
            if (createAccount) "Create your player account" else "Welcome back",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "This account is stored securely on this device. It does not sync to a server.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        if (!createAccount && savedAccounts.isNotEmpty()) {
            SavedAccountPicker(
                accounts = savedAccounts,
                selectedEmail = selectedAccount?.email,
                enabled = !busy,
                onSelect = {
                    email = it
                    password = ""
                    message = null
                }
            )
            Spacer(Modifier.height(16.dp))
        }
        OutlinedTextField(
            value = email,
            onValueChange = { email = it; message = null },
            label = { Text("Email address") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; message = null },
            label = { Text("Password") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        if (createAccount) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = passwordConfirmation,
                onValueChange = { passwordConfirmation = it; message = null },
                label = { Text("Confirm password") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
        }
        message?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (createAccount && password != passwordConfirmation) {
                    message = "The passwords do not match."
                    return@Button
                }
                scope.launch {
                    busy = true
                    val result = if (createAccount) {
                        LocalAuthRepository.signUp(email, password)
                    } else {
                        LocalAuthRepository.signIn(email, password)
                    }
                    message = result.message
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (busy) {
                CircularProgressIndicator()
            } else {
                Text(if (createAccount) "Create account" else "Log in")
            }
        }
        if (showBiometric) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    message = null
                    busy = true
                    BiometricAuthenticator.authenticate(
                        title = "Sign in to Badminton Buddy",
                        subtitle = selectedAccount?.email.orEmpty()
                    ) { result ->
                        busy = false
                        message = when (result) {
                            BiometricResult.Success ->
                                LocalAuthRepository.completeBiometricSignIn(selectedAccount?.email).message
                            BiometricResult.Cancelled -> null
                            is BiometricResult.Failed -> result.message
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign in with Biometrics")
            }
        }
        TextButton(
            onClick = {
                createAccount = !createAccount
                // New account starts blank; returning to sign-in reselects the last account.
                email = if (createAccount) "" else LocalAuthRepository.savedEmail.orEmpty()
                password = ""
                passwordConfirmation = ""
                message = null
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy
        ) {
            Text(
                when {
                    createAccount -> "I already have an account — log in"
                    savedAccounts.isNotEmpty() -> "Add another player account"
                    else -> "New player? Create an account"
                }
            )
        }
    }
}

/** Selectable list of accounts saved on this device; choosing one fills the email field. */
@Composable
private fun SavedAccountPicker(
    accounts: List<LocalAccountSummary>,
    selectedEmail: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Choose an account", style = MaterialTheme.typography.titleSmall)
        accounts.forEach { account ->
            val selected = account.email == selectedEmail
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(account.email) }
                    ),
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                )
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selected, onClick = null, enabled = enabled)
                    Icon(
                        Icons.Default.AccountCircle,
                        contentDescription = null,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Text(
                        account.email,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (account.biometricEnabled) {
                        Icon(Icons.Default.Fingerprint, contentDescription = "Biometric sign-in on")
                    }
                }
            }
        }
    }
}
