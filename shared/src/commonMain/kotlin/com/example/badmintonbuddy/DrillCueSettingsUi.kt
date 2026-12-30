package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

private fun change(update: (DrillCueSettings) -> DrillCueSettings) =
    SettingsRepository.setDrillCues(update(SettingsRepository.drillCues.value))

/** Every drill call option, for the Settings screen. */
@Composable
internal fun DrillCueSettingsSection() {
    val cues by SettingsRepository.drillCues.collectAsState()
    val supported = PlatformDrillSounds.spokenSupported
    PlatformDrillBackground.unavailableMessage?.let { Hint(it) }
    if (supported) {
        CueStyleChips(cues.cueStyle)
        if (cues.cueStyle == CueStyle.NUMBERS) CornerNumbersDiagram(cues.naming)
        if (cues.cueStyle.spoken) {
            LabelledSwitch("Left/right ear", "With headphones, left-side corners play in the left ear and right-side corners in the right. Not used in group mode.", cues.earPanning) { on ->
                change { it.copy(earPanning = on) }
            }
            LabelledSwitch("Lower music during calls", "Music from other apps dips while a call is spoken.", cues.lowerMusic) { on ->
                change { it.copy(lowerMusic = on) }
            }
        }
        SplitStepOptions(cues)
    }
    CountdownStepper(cues)
    CallShotsSwitch(cues)
    CornerLabelOptions(cues)
    GroupModeSwitch(cues)
    LabelledSwitch(
        "Keep screen on during drills",
        if (supported) "For watching the arrow. Turn it off to let the screen sleep; the drill keeps running." else "For watching the arrow.",
        cues.keepScreenOn
    ) { on -> change { it.copy(keepScreenOn = on) } }
}

/** The call options people change from drill to drill. Opens from the Calls row of Footwork setup. */
@Composable
internal fun DrillCallsSheet(config: DrillConfig, onDismiss: () -> Unit) {
    val cues by SettingsRepository.drillCues.collectAsState()
    val audioEnabled by SettingsRepository.audioEnabled.collectAsState()
    val supported = PlatformDrillSounds.spokenSupported
    AppSheet("Calls", onDismiss) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PlatformDrillBackground.unavailableMessage?.let { Hint(it) }
                LabelledSwitch(
                    "Sound", if (audioEnabled) null else "Drills are silent: watch the arrow.",
                    audioEnabled, SettingsRepository::setAudioEnabled
                )
                if (supported && audioEnabled) {
                    CueStyleChips(cues.cueStyle)
                    paceWarning(config)?.let { WarningText(it) }
                    SplitStepOptions(cues)
                }
                CountdownStepper(cues)
                CallShotsSwitch(cues)
                GroupModeSwitch(cues)
                if (supported) {
                    NotificationHint()
                    Hint("The drill keeps running with the screen off. Corner numbers and labels, ear and music options are in Settings.")
                }
            }
        }
    }
}

/** Set when spoken calls would be cut off at the chosen pace. */
@Composable
internal fun paceWarning(config: DrillConfig): String? {
    val cues by SettingsRepository.drillCues.collectAsState()
    val audioEnabled by SettingsRepository.audioEnabled.collectAsState()
    val clipsVersion by PlatformDrillSounds.clipsVersion.collectAsState()
    return remember(config, cues, clipsVersion, audioEnabled) {
        if (!audioEnabled || !PlatformDrillSounds.spokenSupported) null
        else callPaceWarning(config, cues, PlatformDrillSounds::clipMillis)
    }
}

@Composable
private fun CueStyleChips(selected: CueStyle) {
    Text("Cue style", style = MaterialTheme.typography.titleSmall)
    ChoiceChips(CueStyle.entries.map { it to it.label }, selected) { style -> change { it.copy(cueStyle = style) } }
    Hint(
        when (selected) {
            CueStyle.BEEP -> "The same beep for every corner; watch the arrow."
            CueStyle.CORNER_NAMES -> "Says “Front left”, “Back right” and so on, and announces sets and rests."
            CueStyle.NUMBERS -> "Says 1 to 6, the shortest calls, and announces sets and rests."
        }
    )
}

@Composable
private fun SplitStepOptions(cues: DrillCueSettings) {
    LabelledSwitch("Split-step tick", "A short tick before each call, so you land your split step as it comes.", cues.splitStepEnabled) { on ->
        change { it.copy(splitStepEnabled = on) }
    }
    if (cues.splitStepEnabled) {
        ValueStepper(
            label = "Tick before the call",
            value = cues.splitStepLeadMillis.toInt(),
            range = DrillTiming.MIN_SPLIT_STEP_LEAD_MILLIS.toInt()..DrillTiming.MAX_SPLIT_STEP_LEAD_MILLIS.toInt(),
            step = 25,
            common = listOf(150, 200, 250, 300, 400),
            text = { "$it ms" },
            onChange = { lead -> change { it.copy(splitStepLeadMillis = lead.toLong()) } }
        )
    }
}

/** From Start to the first call. */
@Composable
private fun CountdownStepper(cues: DrillCueSettings) {
    ValueStepper(
        label = "Countdown",
        value = cues.countdownSeconds,
        range = DrillTiming.MIN_COUNTDOWN_SECONDS..DrillTiming.MAX_COUNTDOWN_SECONDS,
        step = 1,
        common = listOf(3, 5, 7, 10),
        text = { "$it s" },
        onChange = { seconds -> change { it.copy(countdownSeconds = seconds) } }
    )
    Hint("From Start to the first call, to put the phone away and get to base. After a pause it is ${DrillTiming.RESUME_COUNTDOWN_SECONDS} s.")
}

@Composable
private fun CallShotsSwitch(cues: DrillCueSettings) {
    LabelledSwitch(
        "Call shots",
        "Adds a shot to each corner, such as “Back left, smash”. Patterns use the shot set on each step; random drills pick one that suits the corner.",
        cues.callShots
    ) { on -> change { it.copy(callShots = on) } }
}

/** Playing hand, and whether corners are named by side of the court or by stroke side. */
@Composable
private fun CornerLabelOptions(cues: DrillCueSettings) {
    Text("Playing hand", style = MaterialTheme.typography.titleSmall)
    ChoiceChips(Handedness.entries.map { it to it.label }, cues.handedness) { hand -> change { it.copy(handedness = hand) } }
    Text("Corner labels", style = MaterialTheme.typography.titleSmall)
    ChoiceChips(CornerLabels.entries.map { it to it.label }, cues.cornerLabels) { labels -> change { it.copy(cornerLabels = labels) } }
    if (cues.cornerLabels == CornerLabels.FOREHAND_BACKHAND) {
        Hint(
            "Your forehand side is the ${if (cues.handedness == Handedness.RIGHT) "right" else "left"} of the court. " +
                "The CSV export keeps Left and Right."
        )
    }
}

/** Corner names with the player's label and handedness settings. */
@Composable
internal fun cornerNaming(): CornerNaming {
    val cues by SettingsRepository.drillCues.collectAsState()
    return cues.naming
}

/** Lets a corner's name wrap after its hyphen: in a narrow place "Front-Right" would otherwise split mid-word. */
internal fun wrappable(name: String) = name.replace("-", "-\u200B")

@Composable
private fun GroupModeSwitch(cues: DrillCueSettings) {
    LabelledSwitch("Group mode", "For a phone on a stand or a speaker: a bigger arrow and call, with the movement sensor and speed figures off.", cues.groupMode) { on ->
        change { it.copy(groupMode = on) }
    }
    if (cues.groupMode) Hint("Bluetooth speakers add a short delay, so calls are heard slightly after the arrow changes.")
}

/** Which number is which corner, laid out like the court. Read by TalkBack as one sentence. */
@Composable
private fun CornerNumbersDiagram(naming: CornerNaming) {
    val description = "Corner numbers: " + CourtDirection.entries.joinToString(", ") {
        "${CuePhrases.number(it)} ${CuePhrases.spokenName(it, naming).lowercase()}"
    }
    Column(
        modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "NET",
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary
        )
        CourtDirection.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { corner ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${CuePhrases.number(corner)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(CuePhrases.spokenName(corner, naming), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** Without notification permission the drill still runs, but its Pause and End buttons are hidden. */
@Composable
private fun NotificationHint() {
    var allowed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        allowed = NotificationPermissionHelper.isAllowed()
        onPauseOrDispose { }
    }
    if (!allowed) {
        Hint("Notifications are off, so Pause and End won't show on the lock screen.")
        TextButton(onClick = NotificationPermissionHelper::requestPermissionIfNeeded) { Text("Allow notifications") }
    }
}

@Composable
private fun Hint(text: String) = MutedText(text, style = MaterialTheme.typography.bodySmall)
