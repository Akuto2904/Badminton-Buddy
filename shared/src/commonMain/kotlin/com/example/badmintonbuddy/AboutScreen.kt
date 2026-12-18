package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

const val SETTINGS_DESTINATION = "Settings"
const val ABOUT_DESTINATION = "About"

// TODO before release: replace both placeholders with the real privacy policy URL (e.g. the published
// docs/privacy-policy.md) and a support address. The same URL goes in Play Console › App content.
const val PRIVACY_POLICY_URL = "https://example.com/badminton-buddy/privacy"
const val CONTACT_EMAIL = "support@example.com"

/** An open-source library the app ships, with its licence. */
data class OpenSourceLicence(val name: String, val owner: String, val licence: String, val url: String)

private const val APACHE_2 = "Apache License 2.0"

/** Libraries bundled in the app (runtime dependencies only; build tools and test libraries are left out). */
val openSourceLicences = listOf(
    OpenSourceLicence("Kotlin standard library", "JetBrains", APACHE_2, "https://github.com/JetBrains/kotlin"),
    OpenSourceLicence("kotlinx.coroutines", "JetBrains", APACHE_2, "https://github.com/Kotlin/kotlinx.coroutines"),
    OpenSourceLicence("kotlinx.serialization", "JetBrains", APACHE_2, "https://github.com/Kotlin/kotlinx.serialization"),
    OpenSourceLicence("Compose Multiplatform", "JetBrains / Google", APACHE_2, "https://github.com/JetBrains/compose-multiplatform"),
    OpenSourceLicence("Material Icons", "Google", APACHE_2, "https://github.com/google/material-design-icons"),
    OpenSourceLicence(
        "AndroidX (Activity, Core, Fragment, Lifecycle, Navigation Event, WorkManager)",
        "The Android Open Source Project", APACHE_2, "https://source.android.com"
    ),
    OpenSourceLicence("Ktor", "JetBrains", APACHE_2, "https://github.com/ktorio/ktor"),
    OpenSourceLicence("SQLDelight", "Cash App", APACHE_2, "https://github.com/cashapp/sqldelight"),
    OpenSourceLicence("Multiplatform Settings", "Russell Wolf", APACHE_2, "https://github.com/russhwolf/multiplatform-settings"),
    OpenSourceLicence("cryptography-kotlin", "Oleg Yukhnevich", APACHE_2, "https://github.com/whyoleg/cryptography-kotlin"),
)

/** "1.0.0 (1)" on Android: the version name and the Play version code. Empty if it can't be read. */
@Composable
internal expect fun rememberAppVersion(): String

/** About: version, privacy policy, contact and open-source licences. Opened from Settings. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val version = rememberAppVersion()
    // No browser or mail app installed must not crash the app.
    val open: (String) -> Unit = { uri -> runCatching { uriHandler.openUri(uri) } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppBackButton(onClick = onBack)
                Text(
                    "About",
                    Modifier.padding(start = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            AboutCard("Badminton Buddy") {
                Text(
                    if (version.isBlank()) "Version unavailable" else "Version $version",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    "Footwork drills, scorekeeping, technique guides and form videos. No account, no ads, " +
                        "no analytics: your training data stays on this device.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        item {
            AboutCard("Privacy") {
                Text(
                    "Read how the app handles your data, what is backed up, and what is sent to YouTube.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = { open(PRIVACY_POLICY_URL) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Privacy policy")
                }
            }
        }
        item {
            AboutCard("Contact") {
                Text("Questions, bugs or ideas: $CONTACT_EMAIL", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(
                    onClick = { open("mailto:$CONTACT_EMAIL?subject=Badminton%20Buddy%20$version") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Email us") }
            }
        }
        item {
            Text(
                "Open-source licences",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        items(openSourceLicences, key = { it.name }) { lib ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(lib.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${lib.owner} · ${lib.licence}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        lib.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        item {
            AboutCard("Apache License 2.0") {
                Text(
                    "Licensed under the Apache License, Version 2.0. You may not use these files except in " +
                        "compliance with the License. Unless required by applicable law or agreed to in writing, " +
                        "software distributed under the License is distributed on an \"AS IS\" BASIS, WITHOUT " +
                        "WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = { open("https://www.apache.org/licenses/LICENSE-2.0") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Read the full licence") }
            }
        }
        item {
            Text(
                "YouTube videos are provided by YouTube and remain the property of their creators.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AboutCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}
