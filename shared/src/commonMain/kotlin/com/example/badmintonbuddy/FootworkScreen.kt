package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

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
    val savedPresets by rememberStored(emptyList()) { observeDrillPresets() }
    val ownPatterns by rememberStored(emptyList()) { patterns.observeAll() }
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
                        SectionLabel("FOOTWORK HELPER", color = MaterialTheme.colorScheme.primary)
                        Text(
                            if (session.isDrillActive) "Footwork session" else "Footwork setup",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                MutedText(
                    if (session.isDrillActive) {
                        "React quickly and move to the target zone."
                    } else {
                        "Your pace. Your corners. Your next rally."
                    },
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyLarge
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
