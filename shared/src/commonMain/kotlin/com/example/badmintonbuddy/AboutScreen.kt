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

private const val BSD_3 = "BSD 3-Clause License"
private const val APACHE_2 = "Apache License 2.0"
private const val MIT = "MIT License"

/** MIT requires shipping the copyright notices and licence text with the app. */
private const val MIT_LICENCE_TEXT =
    "QRose: Copyright (c) 2023 Alexander Zhirkevich\n" +
        "SLF4J API: Copyright (c) 2004-2023 QOS.ch. All rights reserved.\n" +
        "kotlin-codepoints: Copyright (c) 2023 cketti\n\n" +
        "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and " +
        "associated documentation files (the \"Software\"), to deal in the Software without restriction, " +
        "including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, " +
        "and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, " +
        "subject to the following conditions:\n\n" +
        "The above copyright notice and this permission notice shall be included in all copies or substantial " +
        "portions of the Software.\n\n" +
        "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT " +
        "LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN " +
        "NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, " +
        "WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE " +
        "SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE."

private const val BSD_LICENCE_TEXT =
    "Protocol Buffers: Copyright 2008 Google Inc. All rights reserved.\n\n" +
        "Redistribution and use in source and binary forms, with or without modification, are permitted provided " +
        "that the following conditions are met:\n\n" +
        "* Redistributions of source code must retain the above copyright notice, this list of conditions and the " +
        "following disclaimer.\n" +
        "* Redistributions in binary form must reproduce the above copyright notice, this list of conditions and " +
        "the following disclaimer in the documentation and/or other materials provided with the distribution.\n" +
        "* Neither the name of Google Inc. nor the names of its contributors may be used to endorse or promote " +
        "products derived from this software without specific prior written permission.\n\n" +
        "THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS \"AS IS\" AND ANY EXPRESS OR IMPLIED " +
        "WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A " +
        "PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR " +
        "ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT " +
        "LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS " +
        "INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR " +
        "TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF " +
        "ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."

/**
 * Libraries bundled in the app, including the ones other libraries bring in (build tools and test libraries
 * are left out). Check against `:androidApp:dependencies --configuration releaseRuntimeClasspath`.
 */
val openSourceLicences = listOf(
    OpenSourceLicence("Kotlin standard library", "JetBrains", APACHE_2, "https://github.com/JetBrains/kotlin"),
    OpenSourceLicence("kotlinx.coroutines", "JetBrains", APACHE_2, "https://github.com/Kotlin/kotlinx.coroutines"),
    OpenSourceLicence("kotlinx.serialization", "JetBrains", APACHE_2, "https://github.com/Kotlin/kotlinx.serialization"),
    OpenSourceLicence("kotlinx-datetime", "JetBrains", APACHE_2, "https://github.com/Kotlin/kotlinx-datetime"),
    OpenSourceLicence("kotlinx-io", "JetBrains", APACHE_2, "https://github.com/Kotlin/kotlinx-io"),
    OpenSourceLicence("Compose Multiplatform", "JetBrains / Google", APACHE_2, "https://github.com/JetBrains/compose-multiplatform"),
    OpenSourceLicence("Material Icons", "Google", APACHE_2, "https://github.com/google/material-design-icons"),
    OpenSourceLicence(
        "AndroidX (Activity, Core, ExifInterface, Fragment, Health Connect, Lifecycle, Media3, Navigation Event, Room, SQLite, Window, WorkManager)",
        "The Android Open Source Project", APACHE_2, "https://source.android.com"
    ),
    OpenSourceLicence("Ktor", "JetBrains", APACHE_2, "https://github.com/ktorio/ktor"),
    OpenSourceLicence("SQLDelight", "Cash App", APACHE_2, "https://github.com/cashapp/sqldelight"),
    OpenSourceLicence("Multiplatform Settings", "Russell Wolf", APACHE_2, "https://github.com/russhwolf/multiplatform-settings"),
    OpenSourceLicence("cryptography-kotlin", "Oleg Yukhnevich", APACHE_2, "https://github.com/whyoleg/cryptography-kotlin"),
    OpenSourceLicence("Okio", "Square", APACHE_2, "https://github.com/square/okio"),
    OpenSourceLicence("kaml", "Charles Korn", APACHE_2, "https://github.com/charleskorn/kaml"),
    OpenSourceLicence("SnakeYAML Engine KMP", "SnakeYAML, Adam Krzemiński", APACHE_2, "https://github.com/krzema12/snakeyaml-engine-kmp"),
    OpenSourceLicence("URLEncoder", "Erik C. Thauvin", APACHE_2, "https://github.com/ethauvin/urlencoder"),
    OpenSourceLicence("Guava", "Google", APACHE_2, "https://github.com/google/guava"),
    OpenSourceLicence("JSpecify", "The JSpecify Authors", APACHE_2, "https://github.com/jspecify/jspecify"),
    OpenSourceLicence("QRose", "Alexander Zhirkevich", MIT, "https://github.com/alexzhirkevich/qrose"),
    OpenSourceLicence(
        "Google Play services (code scanner)", "Google", "Android Software Development Kit License",
        "https://developer.android.com/studio/terms"
    ),
    OpenSourceLicence("SLF4J API", "QOS.ch", MIT, "https://github.com/qos-ch/slf4j"),
    // Bundled inside the Health Connect library.
    OpenSourceLicence("Protocol Buffers", "Google", BSD_3, "https://github.com/protocolbuffers/protobuf"),
    // Copied into SnakeYAML Engine KMP rather than being a dependency of its own.
    OpenSourceLicence("kotlin-codepoints", "cketti", MIT, "https://github.com/cketti/kotlin-codepoints"),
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
                    "Footwork drills, scorekeeping, technique guides and form videos. No account and no ads: " +
                        "your training data stays on this device, in your own Google backup and, if you turn it " +
                        "on, in Health Connect.",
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
            AboutCard("MIT License") {
                Text(MIT_LICENCE_TEXT, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            AboutCard(BSD_3) {
                Text(BSD_LICENCE_TEXT, style = MaterialTheme.typography.bodySmall)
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
