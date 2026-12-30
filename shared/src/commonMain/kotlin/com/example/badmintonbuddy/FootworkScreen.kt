package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel

/** What slides up over Footwork setup. */
private enum class SetupSheet { SAVED, PATTERNS, CALLS }

/**
 * The Footwork tab: set up a drill, or follow the one that is running. Backed by [FootworkViewModel], a
 * thin adapter over the app-wide [DrillSessionController].
 *
 * Setup reads top to bottom as the drill does: where to go ([CornerPickerCard] or [PatternCard]), how
 * fast and how much ([DrillPlanCard]), then the extras ([DrillExtrasCard]). Saved setups, the list of
 * patterns and the call options slide up when asked for.
 */
@Composable
fun FootworkScreen(
    viewModel: FootworkViewModel = viewModel(key = "footwork") { FootworkViewModel() },
    /** Opens the pattern builder, share or import screen by destination name. */
    onOpen: (destination: String) -> Unit = {}
) {
    val uiState = viewModel.uiState
    val config = uiState.config
    val session = uiState.session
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
    } else {
        FootworkSetup(viewModel, config, cueNotice, onOpen)
    }

    if (session.showCompletionDialog) DrillCompleteDialog(session, config, viewModel::dismissCompletionDialog)
}

@Composable
private fun FootworkSetup(
    viewModel: FootworkViewModel,
    config: DrillConfig,
    cueNotice: String?,
    onOpen: (destination: String) -> Unit
) {
    val savedPresets by rememberStored(emptyList()) { observeDrillPresets() }
    val ownPatterns by rememberStored(emptyList()) { patterns.observeAll() }
    var sheet by rememberSaveable { mutableStateOf<SetupSheet?>(null) }
    // Where "Pattern" goes back to after a while on random corners.
    var lastPatternId by rememberSaveable { mutableStateOf<String?>(null) }
    fun leaveFor(destination: String) {
        sheet = null
        onOpen(destination)
    }

    Scaffold(bottomBar = { StartDrillBar(config, viewModel::toggleDrill) }) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                // Wraps to two lines when large text needs it.
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Footwork",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(onClick = { sheet = SetupSheet.SAVED }) {
                        Icon(Icons.Default.Bookmarks, contentDescription = null)
                        Text("Saved setups", Modifier.padding(start = 8.dp))
                    }
                }
            }
            cueNotice?.let { notice ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WarningText(notice, Modifier.weight(1f))
                        TextButton(onClick = viewModel::dismissCueNotice) { Text("OK") }
                    }
                }
            }
            item {
                ChoiceRow(
                    options = listOf(false to "Random corners", true to "Pattern"),
                    selected = config.pattern != null,
                    onPick = { usePattern ->
                        when {
                            !usePattern -> {
                                lastPatternId = config.pattern?.id
                                viewModel.selectPattern(null)
                            }
                            config.pattern == null -> viewModel.selectPattern(
                                (ownPatterns + BuiltInPatterns.ALL).firstOrNull { it.id == lastPatternId } ?: BuiltInPatterns.ALL.first()
                            )
                        }
                    }
                )
            }
            item(key = "where") {
                val pattern = config.pattern
                if (pattern == null) {
                    CornerPickerCard(
                        selected = config.selectedDirections,
                        focus = config.focusDirection,
                        onToggle = viewModel::toggleDirection,
                        onPick = viewModel::setPresetDirections,
                        onClearFocus = viewModel::clearFocusDirection
                    )
                } else {
                    PatternCard(pattern, onChange = { sheet = SetupSheet.PATTERNS })
                }
            }
            item(key = "plan") {
                DrillPlanCard(
                    config = config,
                    onIntervalChange = viewModel::setInterval,
                    onGoalModeChange = viewModel::setGoalMode,
                    onRepsChange = viewModel::setTargetReps,
                    onDurationChange = viewModel::setTargetDuration,
                    onSetsChange = viewModel::setTotalSets
                )
            }
            item(key = "extras") {
                DrillExtrasCard(
                    config = config,
                    onSmart = viewModel::setSmart,
                    onFakeCues = viewModel::setFakeCuesEnabled,
                    onFakeDuration = viewModel::setFakeDuration,
                    onFakeVariance = viewModel::setFakeVarianceEnabled,
                    onFakeVarianceMs = viewModel::setFakeVarianceMs,
                    onTimingVariance = viewModel::setMovementVarianceEnabled,
                    onTimingVarianceSeconds = viewModel::setMovementVarianceSeconds,
                    onOpenCalls = { sheet = SetupSheet.CALLS }
                )
            }
        }
    }

    when (sheet) {
        SetupSheet.SAVED -> SavedSetupsSheet(
            presets = savedPresets,
            current = config,
            onSave = viewModel::saveCurrentPreset,
            onLoad = {
                viewModel.loadPreset(it)
                sheet = null
            },
            onRemove = viewModel::deleteSavedPreset,
            onShare = { leaveFor(shareDestination(it)) },
            onImport = { leaveFor(IMPORT_DRILL_DESTINATION) },
            onDismiss = { sheet = null }
        )
        SetupSheet.PATTERNS -> PatternsSheet(
            own = ownPatterns,
            selectedId = config.pattern?.id,
            onUse = {
                viewModel.selectPattern(it)
                sheet = null
            },
            onDelete = { viewModel.deletePattern(it.id) },
            onOpen = ::leaveFor,
            onDismiss = { sheet = null }
        )
        SetupSheet.CALLS -> DrillCallsSheet(config, onDismiss = { sheet = null })
        null -> Unit
    }
}

/** The start button, always in reach, with how long the drill will take. */
@Composable
private fun StartDrillBar(config: DrillConfig, onStart: () -> Unit) {
    val ready = config.activeDirections.isNotEmpty()
    Button(
        onClick = onStart,
        enabled = ready,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 60.dp),
        shape = RoundedCornerShape(16.dp),
        // Says what is missing, so it has to stay readable.
        colors = ButtonDefaults.buttonColors(disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null)
        Column(Modifier.padding(start = 10.dp)) {
            Text("Start drill", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val detail = if (ready) drillLengthText(config) else "Tap a corner on the court first"
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Shown once every set is done. */
@Composable
private fun DrillCompleteDialog(session: DrillSessionState, config: DrillConfig, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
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
            Button(onClick = onDismiss) {
                Text("Finish")
            }
        },
        dismissButton = { ShareFinishedDrillButton(session.totalCompletedReps, session.activeSeconds) }
    )
}
