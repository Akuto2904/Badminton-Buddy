package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The Health Connect part of the privacy policy. Keep it in step with docs/privacy-policy.md. */
private val HEALTH_PRIVACY = listOf(
    "If you turn on \"Save workouts to Health Connect\" in Settings, Badminton Buddy adds each footwork drill and " +
        "match you finish to Health Connect on your phone as a badminton workout.",
    "Each workout has a start time, an end time and a general title (\"Footwork drill\" or \"Badminton match\"). " +
        "Player names, scores and movement figures are never included.",
    "The app only asks for permission to write exercise. It can't read any of your health data.",
    "Workouts go straight to Health Connect on your phone, never to us or anyone else. Other apps you allow in " +
        "Health Connect can read them, under their own privacy policies.",
    "Deleting a drill or match, or resetting all app data, in Badminton Buddy also deletes its workouts from " +
        "Health Connect. Turning the setting off stops new ones; those already saved stay until you delete them."
)

/** Opened from "privacy policy" on Health Connect's permission screens. */
@Composable
fun HealthPrivacyScreen(onClose: () -> Unit) {
    val dark = SettingsRepository.darkModeEnabled.value || SettingsRepository.highContrastMode.value
    val uriHandler = LocalUriHandler.current
    var linkFailed by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    "Privacy: Health Connect",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                HEALTH_PRIVACY.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Button(
                    onClick = { linkFailed = runCatching { uriHandler.openUri(PRIVACY_POLICY_URL) }.isFailure },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Read the full privacy policy") }
                if (linkFailed) Text("No browser is available. The policy is at $PRIVACY_POLICY_URL")
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
            }
        }
    }
}
