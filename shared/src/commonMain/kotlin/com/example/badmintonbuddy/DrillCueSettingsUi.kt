package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
            CueSwitch("Left/right ear", "With headphones, left-side corners play in the left ear and right-side corners in the right. Not used in group mode.", cues.earPanning) { on ->
                change { it.copy(earPanning = on) }
            }
            CueSwitch("Lower music during calls", "Music from other apps dips while a call is spoken.", cues.lowerMusic) { on ->
                change { it.copy(lowerMusic = on) }
            }
        }
        SplitStepOptions(cues)
    }
    CallShotsSwitch(cues)
    CornerLabelOptions(cues)
    GroupModeSwitch(cues)
    CueSwitch(
        "Keep screen on during drills",
        if (supported) "For watching the arrow. Turn it off to let the screen sleep; the drill keeps running." else "For watching the arrow.",
        cues.keepScreenOn
    ) { on -> change { it.copy(keepScreenOn = on) } }
}

/** The call options people change from drill to drill, with a warning when calls don't fit the pace. */
@Composable
internal fun DrillCallsCard(config: DrillConfig, notice: String?, onDismissNotice: () -> Unit) {
    val cues by SettingsRepository.drillCues.collectAsState()
    val audioEnabled by SettingsRepository.audioEnabled.collectAsState()
    val clipsVersion by PlatformDrillSounds.clipsVersion.collectAsState()
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Calls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            PlatformDrillBackground.unavailableMessage?.let { Hint(it) }
            if (!audioEnabled) Hint("Footwork audio cues are off in Settings, so drills are silent.")
            if (PlatformDrillSounds.spokenSupported) {
                CueStyleChips(cues.cueStyle)
                notice?.let {
                    Warning(it)
                    TextButton(onClick = onDismissNotice) { Text("OK") }
                }
                val warning = remember(config, cues, clipsVersion) {
                    callPaceWarning(config, cues, PlatformDrillSounds::clipMillis)
                }
                if (audioEnabled) warning?.let { Warning(it) }
                SplitStepOptions(cues)
            }
            CallShotsSwitch(cues)
            GroupModeSwitch(cues)
            if (PlatformDrillSounds.spokenSupported) {
                NotificationHint()
                Hint("The drill keeps running with the screen off. Corner numbers and labels, ear and music options are in Settings.")
            }
        }
    }
}

@Composable
private fun CueStyleChips(selected: CueStyle) {
    Text("Cue style", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CueStyle.entries.forEach { style ->
            FilterChip(
                selected = selected == style,
                onClick = { change { it.copy(cueStyle = style) } },
                label = { Text(style.label) }
            )
        }
    }
    Hint(
        when (selected) {
            CueStyle.BEEP -> "The same beep for every corner; watch the arrow."
            CueStyle.CORNER_NAMES -> "Says “Front left”, “Rear right” and so on, and announces sets and rests."
            CueStyle.NUMBERS -> "Says 1 to 6, the shortest calls, and announces sets and rests."
        }
    )
}

@Composable
private fun SplitStepOptions(cues: DrillCueSettings) {
    CueSwitch("Split-step tick", "A short tick before each call, so you land your split step as it comes.", cues.splitStepEnabled) { on ->
        change { it.copy(splitStepEnabled = on) }
    }
    if (cues.splitStepEnabled) {
        val label = "${cues.splitStepLeadMillis} ms before the call"
        Text("Tick: $label", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = cues.splitStepLeadMillis.toFloat(),
            onValueChange = { value ->
                // Whole 25 ms steps.
                val lead = ((value + 12.5f) / 25f).toLong() * 25L
                if (lead != SettingsRepository.drillCues.value.splitStepLeadMillis) change { it.copy(splitStepLeadMillis = lead) }
            },
            valueRange = DrillTiming.MIN_SPLIT_STEP_LEAD_MILLIS.toFloat()..DrillTiming.MAX_SPLIT_STEP_LEAD_MILLIS.toFloat(),
            steps = 9,
            modifier = Modifier.semantics {
                contentDescription = "Split-step tick lead time"
                stateDescription = label
            }
        )
    }
}

@Composable
private fun CallShotsSwitch(cues: DrillCueSettings) {
    CueSwitch(
        "Call shots",
        "Adds a shot to each corner, such as “Rear left, smash”. Patterns use the shot set on each step; random drills pick one that suits the corner.",
        cues.callShots
    ) { on -> change { it.copy(callShots = on) } }
}

/** Playing hand, and whether corners are named by side of the court or by stroke side. */
@Composable
private fun CornerLabelOptions(cues: DrillCueSettings) {
    Text("Playing hand", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Handedness.entries.forEach { hand ->
            FilterChip(
                selected = cues.handedness == hand,
                onClick = { change { it.copy(handedness = hand) } },
                label = { Text(hand.label) }
            )
        }
    }
    Text("Corner labels", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CornerLabels.entries.forEach { labels ->
            FilterChip(
                selected = cues.cornerLabels == labels,
                onClick = { change { it.copy(cornerLabels = labels) } },
                label = { Text(labels.label) }
            )
        }
    }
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

@Composable
private fun GroupModeSwitch(cues: DrillCueSettings) {
    CueSwitch("Group mode", "For a phone on a stand or a speaker: a bigger arrow and call, with the movement sensor and speed figures off.", cues.groupMode) { on ->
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
private fun CueSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.switchRow(value = checked, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Hint(detail)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Warning(text: String) = Text(
    text,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.error
)
