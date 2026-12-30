package com.example.badmintonbuddy

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Full-screen cue shown while a drill runs, sized to read from across the court: a huge rotating arrow
 * and direction name, a slim progress bar, and a compact Pause/Resume + End control row at the bottom.
 */
@Composable
internal fun ActiveDrillFullScreen(
    session: DrillSessionState,
    config: DrillConfig,
    cueNotice: String?,
    onTogglePause: () -> Unit,
    onEnd: () -> Unit,
    onSkipRest: () -> Unit,
    /** Under the status line; during a rest between drills, the one that comes next. */
    drillName: String? = config.pattern?.name
) {
    val cues by SettingsRepository.drillCues.collectAsState()
    // Shown only while a drill is running or paused, so the screen stays awake for exactly that long.
    if (cues.keepScreenOn) KeepScreenOn()
    val group = cues.groupMode
    // Otherwise a fake has to look exactly like a real call, or players learn to spot it instead of recovering.
    val markedFake = session.isFakeActive && cues.markFakes
    val colors = MaterialTheme.colorScheme
    val accent = when {
        session.isPaused -> colors.outline
        session.isResting -> colors.tertiary
        markedFake -> colors.error
        else -> colors.primary
    }
    val rotation by animateFloatAsState(
        targetValue = session.currentDirection?.rotationDegrees ?: 0f,
        animationSpec = tween(durationMillis = 180)
    )
    val direction = session.currentDirection

    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                drillStatus(session, config, cues.markFakes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                textAlign = TextAlign.Center
            )
            drillName?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            if (config.goalMode != DrillGoalMode.CONTINUOUS) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { drillProgress(session, config, cues.markFakes) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                )
            }

            // The drill fell back to beeps; shown here too, since it can start from Today.
            cueNotice?.let {
                Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = colors.error)
            }

            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val cueSize = minOf(maxWidth, maxHeight) * (if (group) 1f else 0.8f)
                when {
                    session.isPaused -> Icon(
                        Icons.Default.Pause,
                        contentDescription = "Drill paused",
                        modifier = Modifier.size(cueSize * 0.5f),
                        tint = accent
                    )
                    session.isResting -> Icon(
                        Icons.Default.Timer,
                        contentDescription = "Rest timer",
                        modifier = Modifier.size(cueSize * 0.5f),
                        tint = accent
                    )
                    session.countdownSeconds != null -> Text(
                        "${session.countdownSeconds}",
                        // Sized by the space it has: it stands in for the arrow, so text size doesn't apply.
                        modifier = Modifier.clearAndSetSemantics {
                            contentDescription = "First call in ${counted(session.countdownSeconds, "second")}"
                        },
                        fontSize = with(LocalDensity.current) { (cueSize * 0.7f).toSp() },
                        lineHeight = with(LocalDensity.current) { (cueSize * 0.8f).toSp() },
                        fontWeight = FontWeight.ExtraBold,
                        color = accent
                    )
                    direction != null -> Icon(
                        Icons.Default.ArrowUpward,
                        // Spoken calls already say the corner; a changing label would make TalkBack repeat it.
                        contentDescription = if (session.spokenCalls) "Direction arrow" else "Move to ${cues.naming.name(direction)}",
                        modifier = Modifier.size(cueSize).rotate(rotation),
                        tint = accent
                    )
                    else -> Box(
                        Modifier.size(cueSize * 0.2f).clip(CircleShape).background(accent)
                    )
                }
            }

            Text(
                text = when {
                    session.isPaused -> "Paused"
                    session.isResting -> "Rest • ${session.restTimeRemaining}s"
                    direction != null -> {
                        val number = if (cues.cueStyle == CueStyle.NUMBERS) CuePhrases.number(direction).toString() + (if (group) "\n" else " • ") else ""
                        number + cues.naming.name(direction) + if (markedFake) "?" else ""
                    }
                    else -> "Get ready…"
                },
                // With spoken calls the drill announces everything itself, so TalkBack stays quiet.
                modifier = Modifier.fillMaxWidth().then(
                    if (session.spokenCalls) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                ),
                style = if (group) {
                    MaterialTheme.typography.displayLarge.copy(fontSize = 80.sp, lineHeight = 84.sp)
                } else {
                    MaterialTheme.typography.displayMedium
                },
                // Large type shrinks to fit narrow screens and large text sizes, and never breaks inside a word.
                softWrap = !group,
                autoSize = if (group) TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = 80.sp) else null,
                maxLines = if (group) 2 else Int.MAX_VALUE,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                color = if (session.isPaused) colors.onBackground else accent
            )

            // Kept as an empty line during rests and marked fakes, so the arrow doesn't jump.
            if (cues.callShots) {
                Text(
                    text = session.currentShot?.label.takeUnless { markedFake }.orEmpty(),
                    modifier = Modifier.fillMaxWidth().then(
                        if (session.spokenCalls) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    ),
                    style = if (group) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    color = colors.onBackground
                )
            }

            if (session.movementSensorActive && !session.isResting && !session.isPaused) {
                Spacer(Modifier.height(8.dp))
                MovementPulseIndicator(
                    pulses = session.movementPulses,
                    isResting = false,
                    currentSpeedMs = session.currentSpeedMs
                )
            }

            Spacer(Modifier.height(12.dp))
            if (session.isResting) {
                OutlinedButton(onClick = onSkipRest, modifier = Modifier.fillMaxWidth()) {
                    val block = session.block?.takeIf { session.isBlockRest }
                    Text(if (block != null) "Skip rest & start drill ${block.number}" else "Skip rest & start set ${session.currentSet + 1}")
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        if (session.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (session.isPaused) "Resume" else "Pause")
                }
                OutlinedButton(
                    onClick = onEnd,
                    modifier = Modifier.weight(1f).height(56.dp).semantics { contentDescription = "End drill" },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("End")
                }
            }
        }
    }
}

/**
 * Live readout of the accelerometer: estimated current movement speed plus a pulse dot that briefly
 * swells on each detected movement burst.
 */
@Composable
private fun MovementPulseIndicator(pulses: Int, isResting: Boolean, currentSpeedMs: Float) {
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(pulses) {
        if (pulses > 0) {
            flash = true
            delay(150L)
            flash = false
        }
    }
    val dotScale by animateFloatAsState(
        targetValue = if (flash) 1.6f else 1f,
        animationSpec = tween(durationMillis = 120)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                val moves = counted(pulses, "movement")
                contentDescription = if (isResting) "Movement sensor paused during rest, $moves detected"
                else "Current speed ${formatSpeed(currentSpeedMs)}, $moves detected"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .scale(dotScale)
                .clip(CircleShape)
                .background(
                    if (isResting) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                )
        )
        MutedText(
            text = (if (isResting) "Movement sensor paused during rest" else "Movement sensor") + " • ${counted(pulses, "move")}",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium
        )
        if (!isResting) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatSpeed(currentSpeedMs),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                MutedText(
                    "Speed now (est.)",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/** The line above the arrow. An unmarked fake reads like the real call that follows it. */
internal fun drillStatus(session: DrillSessionState, config: DrillConfig, markFakes: Boolean): String {
    val block = session.block?.let { "DRILL ${it.number}/${it.count}" }
    val next = "NEXT: " + if (session.isBlockRest) block.orEmpty() else "SET ${session.currentSet + 1}/${config.totalSets}"
    return when {
        session.isPaused -> "PAUSED • " + if (session.isResting) next else listOfNotNull(block, "SET ${session.currentSet}/${config.totalSets}").joinToString(" • ")
        session.isResting -> "REST • $next"
        session.isFakeActive && markFakes -> "FAKE CUE"
        else -> listOfNotNull(block, callingStatus(session, config, markFakes)).joinToString(" • ")
    }
}

private fun callingStatus(session: DrillSessionState, config: DrillConfig, markFakes: Boolean): String = when (config.goalMode) {
    DrillGoalMode.REPS -> "SET ${session.currentSet}/${config.totalSets} • REP ${shownReps(session, markFakes)}/${config.targetReps}"
    DrillGoalMode.TIME -> "SET ${session.currentSet}/${config.totalSets} • ${formatDuration(session.timeRemainingSeconds)}"
    DrillGoalMode.CONTINUOUS -> "SET ${session.currentSet} • REP #${shownReps(session, markFakes)}"
}

/** A real call counts its rep at once, so an unmarked fake has to show that rep as well. */
private fun shownReps(session: DrillSessionState, markFakes: Boolean): Int =
    session.currentSetReps + if (session.isFakeActive && !markFakes) 1 else 0

internal fun drillProgress(session: DrillSessionState, config: DrillConfig, markFakes: Boolean): Float = when (config.goalMode) {
    DrillGoalMode.REPS -> if (config.targetReps > 0) {
        (shownReps(session, markFakes).toFloat() / config.targetReps).coerceIn(0f, 1f)
    } else 0f
    DrillGoalMode.TIME -> if (config.targetDurationSeconds > 0) {
        ((config.targetDurationSeconds - session.timeRemainingSeconds).toFloat() / config.targetDurationSeconds)
            .coerceIn(0f, 1f)
    } else 0f
    DrillGoalMode.CONTINUOUS -> 1f
}
