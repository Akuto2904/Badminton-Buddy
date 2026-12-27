package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * One controller per visit to Scorekeeping, tied to the screen's lifetime: the app stopping (Home,
 * background, screen off) stops the microphone and starting again resumes it if the Voice scoring
 * switch is still on; leaving the screen (Back, a tab, another screen) releases the recogniser. The
 * switch itself lives in the view model, so it's still on when the user comes back.
 */
@Composable
fun rememberVoiceScoringController(scoreboard: ScorekeepingViewModel, permission: MicPermission): VoiceScoringController {
    val controller = remember(scoreboard) {
        VoiceScoringController(
            scoreboard = scoreboard,
            listenerFactory = { callbacks -> VoiceScoreListener(callbacks) },
            speech = TextToSpeechSpeaker(),
            speakConfirmations = { SettingsRepository.voiceConfirmationsSpoken.value }
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentPermission by rememberUpdatedState(permission)
    DisposableEffect(controller, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> controller.onForeground(micAllowed = currentPermission.isGranted())
                Lifecycle.Event.ON_STOP -> controller.onBackground()
                else -> Unit
            }
        }
        // Delivers ON_START at once if the screen is already visible.
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }
    return controller
}

/** Voice scoring controls for the Scorekeeping screen. Tap scoring is unaffected. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceScoringSection(
    scoreboard: ScorekeepingViewModel,
    controller: VoiceScoringController,
    permission: MicPermission
) {
    val speakConfirmations by SettingsRepository.voiceConfirmationsSpoken.collectAsState()
    var showRationale by rememberSaveable { mutableStateOf(false) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    // What to start once the microphone is allowed: continuous voice scoring or a single command.
    var pendingContinuous by rememberSaveable { mutableStateOf<Boolean?>(null) }

    val continuousOn = controller.enabled
    // Checked once per visit: it queries the system for a recognition service.
    val unavailable = remember(controller) { controller.unavailableReason }

    fun begin(continuous: Boolean) {
        if (continuous) controller.setEnabled(true) else controller.listenOnce()
    }

    fun withMicrophone(continuous: Boolean) {
        if (permission.isGranted()) {
            permissionDenied = false
            begin(continuous)
        } else {
            pendingContinuous = continuous
            showRationale = true
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.switchRow(
                    value = continuousOn,
                    enabled = unavailable == null,
                    onValueChange = { on -> if (on) withMicrophone(continuous = true) else controller.setEnabled(false) }
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Voice scoring", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Keep listening and score hands-free on this screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "The screen stays on while voice scoring is on.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = continuousOn, onCheckedChange = null, enabled = unavailable == null)
            }

            if (unavailable != null) {
                Text(unavailable, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            } else {
                // The mic button gets the full width so its label ("Listening for one command…")
                // has room; "What to say" sits underneath instead of squeezing it.
                MicButton(
                    controller = controller,
                    onClick = {
                        when {
                            controller.enabled -> controller.setEnabled(false)
                            controller.singleCommand -> controller.cancelSingleCommand()
                            else -> withMicrophone(continuous = false)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { showHelp = true }) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("What to say")
                }
                Row(
                    modifier = Modifier.switchRow(
                        value = speakConfirmations,
                        onValueChange = SettingsRepository::setVoiceConfirmationsSpoken
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Speak the new score after each command", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = speakConfirmations, onCheckedChange = null)
                }
            }

            if (permissionDenied) {
                Text(
                    "Microphone access is off, so voice scoring can't listen. Tap scoring still works. To use voice " +
                        "scoring, open Settings › Permissions › Microphone and choose Allow.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                permission.openSettings?.let { open ->
                    OutlinedButton(onClick = open) { Text("Open settings") }
                }
            }

            // Always composed so TalkBack announces each new confirmation through the live region.
            val feedback = controller.feedback
            Column(
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (feedback != null) {
                    HorizontalDivider()
                    Text(
                        feedback.message,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (feedback.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (feedback.undoable && scoreboard.canUndo) {
                            TextButton(onClick = controller::undoLast) { Text("Undo") }
                        }
                        TextButton(onClick = controller::dismissFeedback) { Text("Dismiss") }
                    }
                }
            }
        }
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false; pendingContinuous = null },
            icon = { Icon(Icons.Default.Mic, contentDescription = null) },
            title = { Text("Use the microphone for voice scoring?") },
            text = {
                Text(
                    "Badminton Buddy listens only while voice scoring is on or after you tap the mic, and only on " +
                        "this screen. Audio is used only to recognise score commands. It is never recorded or saved. " +
                        "Where your phone supports it, recognition happens on the device; otherwise your phone's speech " +
                        "service (usually Google's) may process the audio online."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    val continuous = pendingContinuous ?: false
                    pendingContinuous = null
                    permission.request { granted ->
                        permissionDenied = !granted
                        if (granted) begin(continuous)
                    }
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showRationale = false; pendingContinuous = null }) { Text("Not now") } }
        )
    }

    if (showHelp) {
        ModalBottomSheet(onDismissRequest = { showHelp = false }) {
            VoiceHelpContent(scoreboard.names, scoreboard.score.config.matchType, onClose = { showHelp = false })
        }
    }
}

/**
 * Large mic toggle whose state is shown by icon and text, not colour alone. It reflects the switch,
 * not the recogniser's internal sessions, so quiet restarts never make it flicker or re-announce.
 */
@Composable
private fun MicButton(controller: VoiceScoringController, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (label, state) = when {
        controller.enabled && controller.foreground -> "Listening…" to "listening"
        controller.enabled -> "Voice scoring on" to "on"
        controller.singleCommand -> "Listening for one command…" to "listening for one command"
        else -> "Tap to say a command" to "off"
    }
    val active = controller.enabled || controller.singleCommand
    val content: @Composable RowScope.() -> Unit = {
        Icon(
            if (active) Icons.Default.Mic else Icons.Default.MicOff,
            contentDescription = null,
            modifier = Modifier.size(32.dp)
        )
        Spacer(Modifier.width(12.dp))
        // Wraps instead of being cut off; the button grows with it (at least 72 dp tall).
        Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    val buttonModifier = modifier
        .heightIn(min = 72.dp)
        .semantics(mergeDescendants = true) {
            contentDescription = "Voice scoring, $state"
            stateDescription = state
            role = Role.Button
        }
    if (active) {
        Button(onClick = onClick, modifier = buttonModifier, content = content)
    } else {
        OutlinedButton(onClick = onClick, modifier = buttonModifier, content = content)
    }
}

@Composable
private fun VoiceHelpContent(names: PlayerNames, type: MatchType, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("What to say", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "Speak after the rally, close to the phone. Use “A” and “B”, or the names from Edit names" +
                if (type == MatchType.DOUBLES) " (either partner names the team)." else ".",
            style = MaterialTheme.typography.bodyMedium
        )
        VoiceScoring.helpPhrases(names, type).forEach { (heading, phrases) ->
            Text(heading, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            phrases.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        }
        Text(
            "If a command isn't clear (no side, both sides, or a name on both teams) nothing changes, and the " +
                "screen shows what was heard.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End).padding(bottom = 16.dp)) { Text("Close") }
    }
}
