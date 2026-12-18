package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun WelcomeOnboardingScreen(onComplete: (String, String) -> Unit) {
    var step by rememberSaveable { mutableStateOf(0) }
    var playerName by rememberSaveable { mutableStateOf("") }
    var skillLevel by rememberSaveable { mutableStateOf(SettingsRepository.SKILL_BEGINNER) }

    // Edge-to-edge (forced on Android 15+): keep clear of the status bar, cutout, navigation bar and
    // keyboard, and scroll when the card doesn't fit (landscape, large text, keyboard open).
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)
        ) {
            Text("BADMINTON BUDDY", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Text(
                if (step == 0) "Welcome to your next rally." else "How do you play?",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (step == 0) "Create a simple player profile to tailor your training and equipment advice."
                else "Choose your current level. You can change it later in Profile settings.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (step == 0) {
                        Text("Create player profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = playerName,
                            onValueChange = { playerName = it.take(40) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Your name (optional)") },
                            singleLine = true
                        )
                        Button(
                            onClick = { step = 1 },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Continue") }
                    } else {
                        Text("Select your skill level", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsRepository.SKILL_LEVELS.forEach { level ->
                                FilterChip(
                                    selected = skillLevel == level,
                                    onClick = { skillLevel = level },
                                    label = { Text(level) }
                                )
                            }
                        }
                        Button(
                            onClick = { onComplete(playerName.trim(), skillLevel) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Build my training home") }
                        OutlinedButton(
                            onClick = { step = 0 },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Back") }
                    }
                }
            }
        }
    }
}
