package com.example.badmintonbuddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.badmintonbuddy.db.SavedDrillPreset
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private fun formatVarianceSeconds(seconds: Float): String {
    val centiseconds = (seconds * 100f).toInt().coerceAtLeast(0)
    return "${centiseconds / 100}.${(centiseconds % 100).toString().padStart(2, '0')}"
}

/**
 * Representation of the six standard badminton court movement zones:
 * Front-Left, Front-Right, Middle-Left, Middle-Right, Back-Left, and Back-Right.
 *
 * @property displayName User-facing full name of the zone.
 * @property shortLabel Compact 2-letter abbreviation for space-constrained UI.
 * @property rotationDegrees Degree to rotate a North-pointing arrow (North = 0°)
 *                           towards this court zone from center base.
 * @property row Court depth row: 0 = Front (Net), 1 = Mid-court, 2 = Rear (Baseline).
 * @property col Court side: 0 = Left side, 1 = Right side.
 */
enum class CourtDirection(
    val displayName: String,
    val shortLabel: String,
    val rotationDegrees: Float,
    val row: Int,
    val col: Int
) {
    FRONT_LEFT("Front-Left", "FL", -45f, 0, 0),
    FRONT_RIGHT("Front-Right", "FR", 45f, 0, 1),
    MIDDLE_LEFT("Middle-Left", "ML", -90f, 1, 0),
    MIDDLE_RIGHT("Middle-Right", "MR", 90f, 1, 1),
    BACK_LEFT("Back-Left", "BL", -135f, 2, 0),
    BACK_RIGHT("Back-Right", "BR", 135f, 2, 1);

    companion object {
        /** All six court zones. */
        val ALL: Set<CourtDirection> = entries.toSet()

        /** Only the left side zones (Front-Left, Middle-Left, Back-Left). */
        val LEFT_SIDE: Set<CourtDirection> = setOf(FRONT_LEFT, MIDDLE_LEFT, BACK_LEFT)

        /** Only the right side zones (Front-Right, Middle-Right, Back-Right). */
        val RIGHT_SIDE: Set<CourtDirection> = setOf(FRONT_RIGHT, MIDDLE_RIGHT, BACK_RIGHT)

        /** Front net zones only. */
        val FRONT_ONLY: Set<CourtDirection> = setOf(FRONT_LEFT, FRONT_RIGHT)

        /** Mid-court flat drive / defense zones only. */
        val MIDDLE_ONLY: Set<CourtDirection> = setOf(MIDDLE_LEFT, MIDDLE_RIGHT)

        /** Rear court overhead zones only. */
        val BACK_ONLY: Set<CourtDirection> = setOf(BACK_LEFT, BACK_RIGHT)

        /** The traditional 4 corners (excluding middle sides). */
        val FOUR_CORNERS: Set<CourtDirection> = setOf(FRONT_LEFT, FRONT_RIGHT, BACK_LEFT, BACK_RIGHT)
    }
}

/**
 * Modes for limiting or terminating a drill session.
 */
enum class DrillGoalMode(val displayName: String) {
    REPS("Rep Limit"),
    TIME("Time Limit"),
    CONTINUOUS("Endless")
}

/**
 * Interactive shadow footwork drill helper screen.
 *
 * Backed by [FootworkViewModel], a thin adapter over the app-wide [DrillSessionController].
 *
 * Features:
 *  - Real-time visual directional arrow pointing towards the target zone.
 *  - 6-zone interactive badminton court display with live active highlight.
 *  - Cadence control: adjustable time between changes (stepper, slider, presets)
 *    functioning both before and live during active drills.
 *  - Training goal & sets system: set a target rep count (e.g. 20 reps),
 *    a target time limit (e.g. 2 minutes), or endless mode, across multiple sets.
 *  - Rest period countdown between sets with a skip option.
 *  - Deceptive fake cues (briefly flashing a false direction to train recovery).
 *  - Set patterns to play in order instead ([DrillPatternsCard]), built in, made by the player or imported.
 *  - Complete customization of active directions (any subset of the 6 zones).
 *  - Beeps or spoken calls on direction changes via [DrillCues], with an optional split-step tick.
 *  - Summary completion dialog upon finishing all sets.
 */
@Composable
fun FootworkScreen(
    onBack: (() -> Unit)? = null,
    viewModel: FootworkViewModel = viewModel(key = "footwork") { FootworkViewModel() },
    /** Opens the pattern builder, share or import screen by destination name. */
    onOpen: (destination: String) -> Unit = {}
) {
    val uiState = viewModel.uiState
    val config = uiState.config
    val session = uiState.session
    val repository = DatabaseProvider.repository
    val savedPresets by remember(repository) {
        repository?.observeDrillPresets() ?: flowOf(emptyList<SavedDrillPreset>())
    }.collectAsState(initial = emptyList())
    val ownPatterns by remember(repository) {
        repository?.patterns?.observeAll() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val naming = cornerNaming()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var showSavePresetDialog by rememberSaveable { mutableStateOf(false) }
    var presetName by rememberSaveable { mutableStateOf("") }
    val hapticFeedback = LocalHapticFeedback.current
    val cueNotice by viewModel.cueNotice.collectAsState()

    // Coming back from the phone's settings may mean a different text-to-speech voice.
    LifecycleResumeEffect(viewModel) {
        viewModel.preloadCues()
        onPauseOrDispose { }
    }

    // A pattern can call the same corner twice in a row; each of those buzzes too.
    LaunchedEffect(session.currentDirection, if (config.pattern != null) session.totalCompletedReps else 0) {
        if (session.currentDirection != null) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    if (session.isDrillActive) {
        ActiveDrillFullScreen(
            session = session,
            config = config,
            cueNotice = cueNotice,
            onTogglePause = viewModel::togglePause,
            onEnd = viewModel::endDrill,
            onSkipRest = viewModel::skipRest
        )
    } else Scaffold(
        bottomBar = {
            Button(
                onClick = viewModel::toggleDrill,
                enabled = session.isDrillActive || config.activeDirections.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (session.isDrillActive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(
                    imageVector = if (session.isDrillActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (session.isDrillActive) "Stop drill" else "Start drill preview")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) {
                        AppBackButton(onClick = onBack)
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(start = if (onBack != null) 12.dp else 0.dp)
                    ) {
                        Text(
                            "FOOTWORK HELPER",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (session.isDrillActive) "Footwork session" else "Footwork setup",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    if (session.isDrillActive) {
                        "React quickly and move to the target zone."
                    } else {
                        "Your pace. Your corners. Your next rally."
                    },
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            config.pattern?.let { pattern ->
                item { SelectedPatternCard(pattern, onClear = { viewModel.selectPattern(null) }) }
            }
            config.focusDirection?.let { focus ->
                item {
                    // Set by "Train this corner" on Progress; changing corners or loading a preset clears it.
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Focus corner: ${naming.name(focus)} (about 40% of cues)",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            TextButton(onClick = viewModel::clearFocusDirection) { Text("Clear focus") }
                        }
                    }
                }
            }
            item {
                ChangeIntervalCard(
                    intervalSeconds = config.intervalSeconds,
                    onIntervalChange = viewModel::setInterval,
                    varianceEnabled = config.movementVarianceEnabled,
                    onVarianceToggle = viewModel::setMovementVarianceEnabled,
                    varianceSeconds = config.movementVarianceSeconds,
                    onVarianceSecondsChange = viewModel::setMovementVarianceSeconds
                )
            }
            item {
                DrillCallsCard(
                    config = config,
                    notice = cueNotice,
                    onDismissNotice = viewModel::dismissCueNotice
                )
            }
            item {
                TrainingGoalCard(
                    isDrillActive = session.isDrillActive,
                    config = config,
                    onGoalModeChange = viewModel::setGoalMode,
                    onTargetRepsChange = viewModel::setTargetReps,
                    onTargetDurationChange = viewModel::setTargetDuration,
                    onTotalSetsChange = viewModel::setTotalSets
                )
            }
            // Corner choices and fake cues only apply to random drills.
            if (config.pattern == null) {
                item {
                    BadmintonCourtCard(
                        isDrillActive = session.isDrillActive,
                        currentDirection = session.currentDirection,
                        isFakeActive = session.isFakeActive,
                        selectedDirections = config.selectedDirections,
                        onToggleDirection = viewModel::toggleDirection
                    )
                }
                item {
                    DirectionCustomizationCard(
                        isDrillActive = session.isDrillActive,
                        selectedDirections = config.selectedDirections,
                        onSelectPreset = viewModel::setPresetDirections,
                        onToggleDirection = viewModel::toggleDirection
                    )
                }
                item {
                    SmartModeCard(isDrillActive = session.isDrillActive, config = config, onToggle = viewModel::setSmart)
                }
                item {
                    DeceptiveCuesCard(
                        isDrillActive = session.isDrillActive,
                        config = config,
                        onFakeToggle = viewModel::setFakeCuesEnabled,
                        onFakeDurationChange = viewModel::setFakeDuration,
                        onFakeVarianceToggle = viewModel::setFakeVarianceEnabled,
                        onFakeVarianceChange = viewModel::setFakeVarianceMs
                    )
                }
            }
            // Keyed, so an opened row stays open when choosing a pattern hides the cards above.
            item(key = "drill-patterns") {
                DrillPatternsCard(
                    own = ownPatterns,
                    selectedId = config.pattern?.id,
                    onUse = { pattern ->
                        viewModel.selectPattern(pattern)
                        scope.launch { listState.scrollToItem(0) }
                    },
                    onDelete = { viewModel.deletePattern(it.id) },
                    onOpen = onOpen
                )
            }
            item {
                SavedDrillPresetsCard(
                    presets = savedPresets,
                    isDrillActive = session.isDrillActive,
                    onSaveClick = {
                        presetName = ""
                        showSavePresetDialog = true
                    },
                    onLoadPreset = viewModel::loadPreset,
                    onDeletePreset = viewModel::deleteSavedPreset,
                    onSharePreset = { onOpen(shareDestination(SharedDrill.Preset(it.name, it.toDrillConfig()))) },
                    patternSelected = config.pattern != null
                )
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Save drill preset") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Preset name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveCurrentPreset(presetName)
                        showSavePresetDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (session.showCompletionDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCompletionDialog,
            title = {
                Text(
                    text = "Workout Complete!",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Excellent work completing your footwork session!")
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Total sets: ${config.totalSets}")
                    Text("Total reps completed: ${session.totalCompletedReps}")
                    Text("Active time: ${SessionMetrics.formatDuration(session.activeSeconds)}")
                    if (session.movementSensorActive) {
                        Text("Movement pulses detected: ${session.movementPulses}")
                        Text("Movement rate: ${SessionMetrics.formatRate(session.movesPerMinute)}")
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        SpeedSummarySection(session.speedSummary, session.reactionSummary, config.activeDirections)
                    }
                    ReactionSummarySection(session.reactionSummary, session.reactionExclusion)
                    Text("Average pace: ${formatIntervalSeconds(config.intervalSeconds.toDouble())} s per move")
                    if (config.goalMode == DrillGoalMode.TIME) {
                        Text("Time per set: ${formatDuration(config.targetDurationSeconds)}")
                    }
                }
            },
            confirmButton = {
                Button(onClick = viewModel::dismissCompletionDialog) {
                    Text("Finish")
                }
            },
            dismissButton = { ShareFinishedDrillButton(session.totalCompletedReps, session.activeSeconds) }
        )
    }
}

/** "1.2", "2.0": one decimal, rounded (stored values can be 1.2000000476837158). */
internal fun formatIntervalSeconds(seconds: Double): String {
    val tenths = kotlin.math.round(seconds * 10).toLong()
    return "${tenths / 10}.${tenths % 10}"
}

/**
 * Plain-language preset summary, e.g. "20 reps × 2 sets • 1.5 s between changes • 4 corners: Front-Left, …".
 * Unknown goal or direction names (from older data) are skipped rather than shown raw.
 */
internal fun drillPresetSummary(
    goalMode: String,
    targetReps: Long,
    targetDurationSeconds: Long,
    totalSets: Long,
    intervalSeconds: Double,
    directionsCsv: String,
    naming: CornerNaming = CornerNaming()
): String {
    val sets = if (totalSets == 1L) "1 set" else "$totalSets sets"
    val goal = when (runCatching { DrillGoalMode.valueOf(goalMode) }.getOrNull()) {
        DrillGoalMode.REPS -> "$targetReps reps × $sets"
        DrillGoalMode.TIME -> "${formatDuration(targetDurationSeconds.toInt())} × $sets"
        DrillGoalMode.CONTINUOUS -> "Endless"
        null -> sets
    }
    val directions = directionsCsv.split(",")
        .mapNotNull { token -> runCatching { CourtDirection.valueOf(token.trim()) }.getOrNull() }
        .distinct()
    val corners = when {
        directions.isEmpty() || directions.size == CourtDirection.entries.size -> "All ${CourtDirection.entries.size} corners"
        directions.size == 1 -> naming.name(directions.single())
        else -> "${directions.size} corners: " + directions.joinToString(", ") { naming.name(it) }
    }
    return "$goal • ${formatIntervalSeconds(intervalSeconds)} s between changes • $corners"
}

@Composable
private fun SavedDrillPresetsCard(
    presets: List<SavedDrillPreset>,
    isDrillActive: Boolean,
    onSaveClick: () -> Unit,
    onLoadPreset: (SavedDrillPreset) -> Unit,
    onDeletePreset: (Long) -> Unit,
    onSharePreset: (SavedDrillPreset) -> Unit,
    patternSelected: Boolean
) {
    val naming = cornerNaming()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Title and button on separate lines, so neither gets squeezed at large text sizes.
            Text("Saved drill presets", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = onSaveClick, enabled = !isDrillActive) {
                Text("Save current setup as a preset")
            }
            if (patternSelected) {
                Text(
                    "A preset saves the pace, goal, sets and corners, not the selected pattern. Loading one goes back to random corners.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (presets.isEmpty()) {
                Text(
                    "Save your setup to load it again later.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                presets.forEach { preset ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(preset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            drillPresetSummary(
                                preset.goalMode, preset.targetReps, preset.targetDurationSeconds,
                                preset.totalSets, preset.intervalSeconds, preset.directionsCsv, naming
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onLoadPreset(preset) },
                                enabled = !isDrillActive
                            ) { Text("Load setup") }
                            TextButton(onClick = { onSharePreset(preset) }) { Text("Share") }
                            TextButton(onClick = { onDeletePreset(preset.id) }) { Text("Remove") }
                        }
                    }
                    if (preset != presets.last()) HorizontalDivider()
                }
            }
        }
    }
}

// =============================================================================
// SUB-COMPOSABLES
// =============================================================================

/**
 * Live readout of the accelerometer: estimated current movement speed plus a pulse dot that briefly
 * swells on each detected movement burst.
 */
@Composable
internal fun MovementPulseIndicator(pulses: Int, isResting: Boolean, currentSpeedMs: Float) {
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
            .semantics(mergeDescendants = true) {
                contentDescription = if (isResting) "Movement sensor paused during rest, $pulses movements detected"
                else "Current speed ${formatSpeed(currentSpeedMs)}, $pulses movements detected"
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
        Text(
            text = if (isResting) "Movement sensor paused during rest • $pulses moves"
            else "Movement sensor • $pulses moves",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!isResting) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatSpeed(currentSpeedMs),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Speed now (est.)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Completion-dialog section: overall average/top speed with an expandable per-direction table. */
@Composable
private fun SpeedSummarySection(summary: MovementSpeedSummary?, reactions: ReactionSummary?, directions: Set<CourtDirection>) {
    var showDirections by rememberSaveable { mutableStateOf(false) }
    if (summary == null || !summary.hasData) {
        Text(
            "No movement speed was measured. Keep your phone in a pocket or in your hand during drills.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (summary == null) return
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SpeedStat(formatSpeed(summary.averageMs), "Average speed")
            SpeedStat(formatSpeed(summary.topMs), "Top speed")
        }
        Text(
            "Estimated by your phone's motion sensor from ${summary.moves} measured moves (each move's peak speed).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    TextButton(onClick = { showDirections = !showDirections }) {
        Text(if (showDirections) "Hide figures by direction" else "View figures by direction")
    }
    if (showDirections) {
        val naming = cornerNaming()
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Direction", Modifier.weight(1.4f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Moves", Modifier.weight(0.8f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Avg", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("Top", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            if (reactions != null) {
                Text("React", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        SessionMetrics.directionFigures(directions, summary.perDirection).forEach { row ->
            val reaction = reactions?.medianFor(row.direction)?.let(::formatReaction)
            Row(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "${naming.name(row.direction)}: ${row.moves} moves, " +
                        "average ${formatSpeed(row.averageMs)}, top ${formatSpeed(row.topMs)}" +
                        if (reactions != null) ", reaction ${reaction ?: "not measured"}" else ""
                }
            ) {
                Text(naming.name(row.direction), Modifier.weight(1.4f), style = MaterialTheme.typography.bodySmall)
                Text("${row.moves}", Modifier.weight(0.8f), style = MaterialTheme.typography.bodySmall)
                Text(formatSpeed(row.averageMs), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(
                    formatSpeed(row.topMs),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (row.moves > 0 && row.topMs == summary.topMs) FontWeight.Bold else FontWeight.Normal
                )
                if (reactions != null) {
                    Text(reaction ?: "–", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Completion-dialog section: reaction time and fakes, or why there is none. */
@Composable
private fun ReactionSummarySection(summary: ReactionSummary?, exclusion: ReactionExclusion?) {
    val note = MaterialTheme.typography.bodySmall
    val noteColor = MaterialTheme.colorScheme.onSurfaceVariant
    if (exclusion != null) {
        Text(exclusion.message, style = note, color = noteColor)
        return
    }
    if (summary == null) return
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    val median = summary.medianMs
    if (median == null) {
        Text(
            "No reaction time was measured. Stand still until each call, then move. $PHONE_PLACEMENT_TIP",
            style = note,
            color = noteColor
        )
    } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SpeedStat(formatReaction(median), "Reaction time")
            summary.bestMs?.let { SpeedStat(formatReaction(it), "Best") }
        }
        Text(
            "Estimated from ${summary.valid} measured reactions (the middle one). " +
                "Started too early: ${summary.anticipated}. Missed: ${summary.missed}. $PHONE_PLACEMENT_TIP",
            style = note,
            color = noteColor
        )
    }
    fakeCueResult(summary)?.let { Text(it) }
}

@Composable
private fun SpeedStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Dedicated card to adjust the time between direction changes (cadence).
 * Fully functional both when stopped and on-the-fly during active drilling.
 */
@Composable
private fun ChangeIntervalCard(
    intervalSeconds: Float,
    onIntervalChange: (Float) -> Unit,
    varianceEnabled: Boolean,
    onVarianceToggle: (Boolean) -> Unit,
    varianceSeconds: Float,
    onVarianceSecondsChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // --- BASE PACE SETTINGS ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The title takes the leftover width and wraps; the value badge never breaks.
                Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Time Between Changes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "${formatIntervalSeconds(intervalSeconds.toDouble())} s",
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onIntervalChange((intervalSeconds - 0.1f).coerceAtLeast(0.6f)) }) {
                    Icon(imageVector = Icons.Default.Remove, contentDescription = "Decrease interval")
                }
                Slider(
                    value = intervalSeconds,
                    onValueChange = onIntervalChange,
                    valueRange = 0.6f..10.0f,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onIntervalChange((intervalSeconds + 0.1f).coerceAtMost(10.0f)) }) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "Increase interval")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // --- MOVEMENT VARIANCE SETTINGS ---
            Row(
                modifier = Modifier.switchRow(value = varianceEnabled, onValueChange = onVarianceToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Random Timing Variance",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Adds random unpredictability to pace",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = varianceEnabled,
                    onCheckedChange = null
                )
            }

            AnimatedVisibility(visible = varianceEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Variance Window:",
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = "0 to ${formatVarianceSeconds(varianceSeconds)} s",
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onVarianceSecondsChange((varianceSeconds - 0.05f).coerceAtLeast(0.05f)) }) {
                            Icon(imageVector = Icons.Default.Remove, contentDescription = "Decrease variance")
                        }
                        Slider(
                            value = varianceSeconds,
                            onValueChange = { onVarianceSecondsChange(it) },
                            valueRange = 0.05f..0.5f,
                            steps = 8, // Snaps to 0.05 increments between 0.05 and 0.5
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onVarianceSecondsChange((varianceSeconds + 0.05f).coerceAtMost(0.5f)) }) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "Increase variance")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Card for configuring training goals: Rep Limit (e.g. 20 reps),
 * Time Limit (e.g. 2 minutes), or Endless, across multiple sets.
 */
@Composable
private fun TrainingGoalCard(
    isDrillActive: Boolean,
    config: DrillConfig,
    onGoalModeChange: (DrillGoalMode) -> Unit,
    onTargetRepsChange: (Int) -> Unit,
    onTargetDurationChange: (Int) -> Unit,
    onTotalSetsChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Training Goal & Sets",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Goal Mode Selector: Reps vs Time vs Endless
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DrillGoalMode.entries.forEach { mode ->
                    FilterChip(
                        selected = config.goalMode == mode,
                        onClick = { if (!isDrillActive) onGoalModeChange(mode) },
                        enabled = !isDrillActive,
                        label = { Text(mode.displayName) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider()

            // Option 1: Rep Limit (e.g. 20 reps)
            if (config.goalMode == DrillGoalMode.REPS) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reps per Set:",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onTargetRepsChange((config.targetReps - 5).coerceAtLeast(5)) },
                                enabled = !isDrillActive && config.targetReps > 5
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease reps")
                            }
                            Text(
                                text = "${config.targetReps} reps",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = { onTargetRepsChange((config.targetReps + 5).coerceAtMost(100)) },
                                enabled = !isDrillActive && config.targetReps < 100
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Increase reps")
                            }
                        }
                    }

                    // Quick rep presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(10, 15, 20, 30, 50).forEach { preset ->
                            FilterChip(
                                selected = config.targetReps == preset,
                                onClick = { if (!isDrillActive) onTargetRepsChange(preset) },
                                enabled = !isDrillActive,
                                label = { Text("$preset") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Option 2: Time Limit (e.g. 2 minutes)
            if (config.goalMode == DrillGoalMode.TIME) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Duration per Set:",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onTargetDurationChange((config.targetDurationSeconds - 15).coerceAtLeast(15)) },
                                enabled = !isDrillActive && config.targetDurationSeconds > 15
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease time")
                            }
                            Text(
                                text = formatDuration(config.targetDurationSeconds),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = { onTargetDurationChange((config.targetDurationSeconds + 15).coerceAtMost(600)) },
                                enabled = !isDrillActive && config.targetDurationSeconds < 600
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Increase time")
                            }
                        }
                    }

                    // Quick time presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(30 to "30s", 60 to "1m", 120 to "2m", 180 to "3m", 300 to "5m").forEach { (secs, label) ->
                            FilterChip(
                                selected = config.targetDurationSeconds == secs,
                                onClick = { if (!isDrillActive) onTargetDurationChange(secs) },
                                enabled = !isDrillActive,
                                label = { Text(label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            // Number of Sets Configuration
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Number of Sets:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onTotalSetsChange((config.totalSets - 1).coerceAtLeast(1)) },
                            enabled = !isDrillActive && config.totalSets > 1
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease sets")
                        }
                        Text(
                            text = "${config.totalSets} set(s)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = { onTotalSetsChange((config.totalSets + 1).coerceAtMost(10)) },
                            enabled = !isDrillActive && config.totalSets < 10
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Increase sets")
                        }
                    }
                }

                // Quick set presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1, 2, 3, 5).forEach { sets ->
                        FilterChip(
                            selected = config.totalSets == sets,
                            onClick = { if (!isDrillActive) onTotalSetsChange(sets) },
                            enabled = !isDrillActive,
                            label = { Text("$sets ${if (sets == 1) "Set" else "Sets"}") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Visual badminton court representation with a 3x2 grid of zones:
 * Front-Left, Front-Right, Middle-Left, Middle-Right, Back-Left, Back-Right.
 */
@Composable
private fun BadmintonCourtCard(
    isDrillActive: Boolean,
    currentDirection: CourtDirection?,
    isFakeActive: Boolean,
    selectedDirections: Set<CourtDirection>,
    onToggleDirection: (CourtDirection) -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Badminton Court Map",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isDrillActive) "Active Drill" else "Tap a zone to toggle",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Net marker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "  NET  ",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Front Row: Front-Left & Front-Right
                    CourtRow(
                        left = CourtDirection.FRONT_LEFT,
                        right = CourtDirection.FRONT_RIGHT,
                        currentDirection = currentDirection,
                        isFakeActive = isFakeActive,
                        selectedDirections = selectedDirections,
                        isDrillActive = isDrillActive,
                        onToggle = onToggleDirection
                    )

                    // Middle Row: Middle-Left & Middle-Right
                    CourtRow(
                        left = CourtDirection.MIDDLE_LEFT,
                        right = CourtDirection.MIDDLE_RIGHT,
                        currentDirection = currentDirection,
                        isFakeActive = isFakeActive,
                        selectedDirections = selectedDirections,
                        isDrillActive = isDrillActive,
                        onToggle = onToggleDirection
                    )

                    // Back Row: Back-Left & Back-Right
                    CourtRow(
                        left = CourtDirection.BACK_LEFT,
                        right = CourtDirection.BACK_RIGHT,
                        currentDirection = currentDirection,
                        isFakeActive = isFakeActive,
                        selectedDirections = selectedDirections,
                        isDrillActive = isDrillActive,
                        onToggle = onToggleDirection
                    )

                    // Baseline marker
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(),
                        thickness = 2.dp,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        text = "REAR BASELINE",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CourtRow(
    left: CourtDirection,
    right: CourtDirection,
    currentDirection: CourtDirection?,
    isFakeActive: Boolean,
    selectedDirections: Set<CourtDirection>,
    isDrillActive: Boolean,
    onToggle: (CourtDirection) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CourtZoneBox(
            direction = left,
            modifier = Modifier.weight(1f),
            isActive = currentDirection == left,
            isFake = isFakeActive && currentDirection == left,
            isSelected = selectedDirections.contains(left),
            isDrillActive = isDrillActive,
            onClick = { onToggle(left) }
        )
        CourtZoneBox(
            direction = right,
            modifier = Modifier.weight(1f),
            isActive = currentDirection == right,
            isFake = isFakeActive && currentDirection == right,
            isSelected = selectedDirections.contains(right),
            isDrillActive = isDrillActive,
            onClick = { onToggle(right) }
        )
    }
}

@Composable
private fun CourtZoneBox(
    direction: CourtDirection,
    modifier: Modifier = Modifier,
    isActive: Boolean,
    isFake: Boolean,
    isSelected: Boolean,
    isDrillActive: Boolean,
    onClick: () -> Unit
) {
    val naming = cornerNaming()
    val backgroundColor = when {
        isFake -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }

    val contentColor = when {
        isFake -> MaterialTheme.colorScheme.onError
        isActive -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }

    val border = when {
        isFake -> BorderStroke(2.dp, MaterialTheme.colorScheme.error)
        isActive -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(naming.name(direction))
                    when {
                        isFake -> append(", fake direction")
                        isActive -> append(", active drill target")
                        isSelected -> append(", selected zone")
                        else -> append(", unselected zone")
                    }
                    if (isDrillActive) {
                        append(", selection unavailable during the drill")
                    } else {
                        append(", double tap to toggle")
                    }
                }
                role = Role.Button
            }
            .clickable(enabled = !isDrillActive, onClick = onClick),
        color = backgroundColor,
        border = border,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = naming.name(direction),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isActive || isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = contentColor
                )
                Text(
                    text = naming.shortName(direction),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f)
                )
            }

            if (isActive) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Direction arrow toward ${naming.name(direction)}",
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(direction.rotationDegrees),
                    tint = contentColor
                )
            } else if (isSelected && !isDrillActive) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Direction customisation with 1-tap presets and custom individual toggles.
 */
@Composable
private fun DirectionCustomizationCard(
    isDrillActive: Boolean,
    selectedDirections: Set<CourtDirection>,
    onSelectPreset: (Set<CourtDirection>) -> Unit,
    onToggleDirection: (CourtDirection) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Direction Selection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "${selectedDirections.size} / 6 Active",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selectedDirections.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Quick Presets:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Preset filter chips
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PresetChip("All 6", isDrillActive, selectedDirections == CourtDirection.ALL) {
                    onSelectPreset(CourtDirection.ALL)
                }
                PresetChip(sideLabel(0), isDrillActive, selectedDirections == CourtDirection.LEFT_SIDE) {
                    onSelectPreset(CourtDirection.LEFT_SIDE)
                }
                PresetChip(sideLabel(1), isDrillActive, selectedDirections == CourtDirection.RIGHT_SIDE) {
                    onSelectPreset(CourtDirection.RIGHT_SIDE)
                }
                PresetChip("4 Corners", isDrillActive, selectedDirections == CourtDirection.FOUR_CORNERS) {
                    onSelectPreset(CourtDirection.FOUR_CORNERS)
                }
                PresetChip("Front Only", isDrillActive, selectedDirections == CourtDirection.FRONT_ONLY) {
                    onSelectPreset(CourtDirection.FRONT_ONLY)
                }
                PresetChip("Middle Only", isDrillActive, selectedDirections == CourtDirection.MIDDLE_ONLY) {
                    onSelectPreset(CourtDirection.MIDDLE_ONLY)
                }
                PresetChip("Back Only", isDrillActive, selectedDirections == CourtDirection.BACK_ONLY) {
                    onSelectPreset(CourtDirection.BACK_ONLY)
                }
            }

            HorizontalDivider()

            Text(
                text = "Individual Zone Toggles:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val naming = cornerNaming()
                CourtDirection.entries.forEach { direction ->
                    val isChecked = selectedDirections.contains(direction)
                    FilterChip(
                        selected = isChecked,
                        onClick = { if (!isDrillActive) onToggleDirection(direction) },
                        enabled = !isDrillActive,
                        label = { Text(naming.name(direction)) },
                        leadingIcon = if (isChecked) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null
                    )
                }
            }
        }
    }
}

/** "Left Side Only", or "Backhand Side Only" with forehand/backhand labels. */
@Composable
private fun sideLabel(col: Int): String {
    val naming = cornerNaming()
    val corner = CourtDirection.entries.first { it.col == col }
    return "${naming.name(corner).substringAfter('-')} Side Only"
}

@Composable
private fun PresetChip(
    label: String,
    disabled: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        enabled = !disabled,
        label = { Text(label) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            labelColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        ),
        border = AssistChipDefaults.assistChipBorder(
            enabled = !disabled,
            borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    )
}

@Composable
private fun SmartModeCard(isDrillActive: Boolean, config: DrillConfig, onToggle: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.switchRow(value = config.smart, enabled = !isDrillActive, onValueChange = onToggle),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Smart", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Targets your slow corners",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = config.smart, onCheckedChange = null, enabled = !isDrillActive)
            }
            if (config.smart) {
                Text(
                    if (config.selectedDirections.size < 3) {
                        "Choose at least 3 corners, or there is nothing to favour."
                    } else {
                        "Goes by your average speed to each corner: in this drill once each has been called " +
                            "${SmartWeights.MIN_CUES} times, and in your last ${SmartWeights.SESSIONS} drills until then. " +
                            "A call you don't move for counts as slow. $PHONE_PLACEMENT_TIP"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Card for toggling and configuring deceptive fake direction flashes.
 */
@Composable
private fun DeceptiveCuesCard(
    isDrillActive: Boolean,
    config: DrillConfig,
    onFakeToggle: (Boolean) -> Unit,
    onFakeDurationChange: (Long) -> Unit,
    onFakeVarianceToggle: (Boolean) -> Unit,
    onFakeVarianceChange: (Long) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.switchRow(
                    value = config.fakeCuesEnabled,
                    enabled = !isDrillActive,
                    onValueChange = onFakeToggle
                ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.FlashOn,
                        contentDescription = null,
                        tint = if (config.fakeCuesEnabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Deceptive / Fake Cues",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Briefly flashes a false direction",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = config.fakeCuesEnabled,
                    onCheckedChange = null,
                    enabled = !isDrillActive
                )
            }

            AnimatedVisibility(visible = config.fakeCuesEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // --- BASE FAKE DURATION ---
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Base Fake Duration:",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${config.fakeDurationMs} ms",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onFakeDurationChange((config.fakeDurationMs - 25L).coerceAtLeast(1L)) },
                                enabled = !isDrillActive && config.fakeDurationMs > 1L
                            ) {
                                Icon(imageVector = Icons.Default.Remove, contentDescription = "Decrease")
                            }
                            Slider(
                                value = config.fakeDurationMs.toFloat(),
                                onValueChange = { onFakeDurationChange(it.toLong().coerceIn(1L, 1000L)) },
                                valueRange = 1f..1000f,
                                modifier = Modifier.weight(1f),
                                enabled = !isDrillActive
                            )
                            IconButton(
                                onClick = { onFakeDurationChange((config.fakeDurationMs + 25L).coerceAtMost(1000L)) },
                                enabled = !isDrillActive && config.fakeDurationMs < 1000L
                            ) {
                                Icon(imageVector = Icons.Default.Add, contentDescription = "Increase")
                            }
                        }
                    }

                    HorizontalDivider()

                    // --- FAKE VARIANCE SETTINGS ---
                    Row(
                        modifier = Modifier.switchRow(
                            value = config.fakeVarianceEnabled,
                            enabled = !isDrillActive,
                            onValueChange = onFakeVarianceToggle
                        ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Random Fake Variance",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Switch(
                            checked = config.fakeVarianceEnabled,
                            onCheckedChange = null,
                            enabled = !isDrillActive
                        )
                    }

                    AnimatedVisibility(visible = config.fakeVarianceEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Variance Window:",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "0 to ${config.fakeVarianceMs} ms",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onFakeVarianceChange((config.fakeVarianceMs - 50L).coerceAtLeast(50L)) },
                                    enabled = !isDrillActive
                                ) {
                                    Icon(imageVector = Icons.Default.Remove, contentDescription = "Decrease")
                                }
                                Slider(
                                    value = config.fakeVarianceMs.toFloat(),
                                    onValueChange = { onFakeVarianceChange(it.toLong()) },
                                    valueRange = 50f..500f,
                                    steps = 8, // Snaps to 50ms increments
                                    modifier = Modifier.weight(1f),
                                    enabled = !isDrillActive
                                )
                                IconButton(
                                    onClick = { onFakeVarianceChange((config.fakeVarianceMs + 50L).coerceAtMost(500L)) },
                                    enabled = !isDrillActive
                                ) {
                                    Icon(imageVector = Icons.Default.Add, contentDescription = "Increase")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
