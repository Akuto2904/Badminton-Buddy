package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The extras a drill can have, one row each. A switch that is on shows its own settings underneath, so
 * the card stays short until they are wanted. Smart and fake cues are for random drills only.
 */
@Composable
internal fun DrillExtrasCard(
    config: DrillConfig,
    onSmart: (Boolean) -> Unit,
    onFakeCues: (Boolean) -> Unit,
    onFakeDuration: (Long) -> Unit,
    onFakeVariance: (Boolean) -> Unit,
    onFakeVarianceMs: (Long) -> Unit,
    onTimingVariance: (Boolean) -> Unit,
    onTimingVarianceSeconds: (Float) -> Unit,
    onOpenCalls: () -> Unit
) {
    val cues by SettingsRepository.drillCues.collectAsState()
    Card(Modifier.fillMaxWidth()) {
        CallsRow(onOpenCalls)
        if (config.pattern == null) {
            Extra {
                LabelledSwitch("Smart", "More calls to your slow corners", config.smart, onSmart)
                if (config.smart) SmartDetail(config)
            }
            Extra {
                LabelledSwitch("Fake cues", "Some calls show a false direction first", config.fakeCuesEnabled, onFakeCues)
                if (config.fakeCuesEnabled) {
                    LabelledSwitch("Show which are fake", "In red with a question mark, while you learn them", cues.markFakes) { on ->
                        SettingsRepository.setDrillCues(cues.copy(markFakes = on))
                    }
                    ValueStepper(
                        label = "Fake shows for",
                        value = config.fakeDurationMs.toInt(),
                        range = 25..1000,
                        step = 25,
                        common = listOf(100, 200, 300, 400, 500, 750, 1000),
                        text = { "$it ms" },
                        onChange = { onFakeDuration(it.toLong()) }
                    )
                    LabelledSwitch("Vary how long", null, config.fakeVarianceEnabled, onFakeVariance)
                    if (config.fakeVarianceEnabled) {
                        ValueStepper(
                            label = "Longer by up to",
                            value = config.fakeVarianceMs.toInt(),
                            range = DrillTiming.MIN_FAKE_VARIANCE_MILLIS.toInt()..DrillTiming.MAX_FAKE_VARIANCE_MILLIS.toInt(),
                            step = 50,
                            common = listOf(50, 100, 200, 300, 500),
                            text = { "$it ms" },
                            onChange = { onFakeVarianceMs(it.toLong()) }
                        )
                    }
                }
            }
        }
        Extra {
            LabelledSwitch("Random timing", "Some calls come a little later", config.movementVarianceEnabled, onTimingVariance)
            if (config.movementVarianceEnabled) {
                ValueStepper(
                    label = "Later by up to",
                    // In hundredths of a second.
                    value = (config.movementVarianceSeconds * 100).roundToInt(),
                    range = 5..50,
                    step = 5,
                    common = listOf(10, 20, 30, 40, 50),
                    text = { "${it / 100}.${(it % 100).toString().padStart(2, '0')} s" },
                    onChange = { onTimingVarianceSeconds(it / 100f) }
                )
            }
        }
    }
}

/** What the calls sound like now; opens the call options. */
@Composable
private fun CallsRow(onOpen: () -> Unit) {
    val cues by SettingsRepository.drillCues.collectAsState()
    val audioOn by SettingsRepository.audioEnabled.collectAsState()
    LinkRow(
        title = "Calls",
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        detail = callsSummary(cues, audioOn, PlatformDrillSounds.spokenSupported),
        onClick = onOpen
    )
}

/** "Corner names, 5 s countdown, group mode": the call options that are on. */
internal fun callsSummary(cues: DrillCueSettings, audioOn: Boolean, spokenSupported: Boolean): String = buildList {
    add(if (!audioOn) "Silent" else if (spokenSupported) cues.cueStyle.label else CueStyle.BEEP.label)
    add("${cues.countdownSeconds} s countdown")
    if (audioOn && spokenSupported && cues.splitStepEnabled) add("split-step tick")
    if (cues.callShots) add("shots")
    if (cues.groupMode) add("group mode")
}.joinToString(", ")

@Composable
private fun Extra(content: @Composable ColumnScope.() -> Unit) {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun SmartDetail(config: DrillConfig) = MutedText(
    if (config.selectedDirections.size < 3) {
        "Choose at least 3 corners, or there is nothing to favour."
    } else {
        "Goes by your average speed to each corner against the one opposite: in this drill once each has been called " +
            "${SmartWeights.MIN_CUES} times, and in your last ${SmartWeights.SESSIONS} drills until then. " +
            "A call you don't move for counts as slow. $PHONE_PLACEMENT_TIP"
    },
    style = MaterialTheme.typography.bodySmall
)
