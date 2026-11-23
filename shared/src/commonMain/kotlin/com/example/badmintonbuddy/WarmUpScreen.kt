package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun WarmUpScreen(
    onBack: () -> Unit,
    viewModel: WarmUpViewModel = viewModel(key = "warm-up") { WarmUpViewModel() }
) {
    DisposableEffect(Unit) { onDispose { viewModel.stopTimer() } }
    val routine = viewModel.routine
    val timer = viewModel.timer

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppBackButton(onClick = onBack)
                Text(WARM_UP_DESTINATION, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoutinePhase.entries.forEach { phase ->
                    FilterChip(
                        selected = viewModel.phase == phase,
                        onClick = { viewModel.selectPhase(phase) },
                        label = { Text(phase.label) }
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(routine.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${routine.summary} • ~${(routine.totalSeconds + 59) / 60} min",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-start next exercise", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.autoAdvance, onCheckedChange = { viewModel.toggleAutoAdvance() })
                }
            }
        }
        items(routine.exercises, key = { it.id }) { exercise ->
            ExerciseCard(
                exercise = exercise,
                timer = timer.takeIf { it.exerciseId == exercise.id },
                onStart = { viewModel.start(exercise) },
                onPause = viewModel::pause,
                onResume = viewModel::resume,
                onStop = viewModel::stopTimer
            )
        }
    }
}

@Composable
private fun ExerciseCard(
    exercise: WarmUpExercise,
    timer: ExerciseTimerState?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit
) {
    val active = timer != null
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (active) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExerciseIllustration(exercise)
            Text(exercise.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Focus: ${exercise.focus}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "${exercise.prescription} • ${ExerciseTimerRules.format(exercise.timerSeconds)}",
                style = MaterialTheme.typography.bodyMedium
            )
            exercise.cues.forEachIndexed { i, cue ->
                Text("${i + 1}. $cue", style = MaterialTheme.typography.bodySmall)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (timer == null) {
                    OutlinedButton(onClick = onStart) { Text("Start timer") }
                } else {
                    Text(
                        if (timer.isFinished) "Done!" else ExerciseTimerRules.format(timer.remainingSeconds),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    when {
                        timer.isFinished -> Button(onClick = onStart) { Text("Repeat") }
                        timer.isRunning -> Button(onClick = onPause) { Text("Pause") }
                        else -> Button(onClick = onResume) { Text("Resume") }
                    }
                    OutlinedButton(onClick = onStop) { Text("Stop") }
                }
            }
        }
    }
}

/**
 * Framed illustration slot for an exercise. Shows a neutral vector placeholder until custom art is
 * supplied via [art]; either way the frame carries a descriptive content description.
 */
@Composable
fun ExerciseIllustration(
    exercise: WarmUpExercise,
    modifier: Modifier = Modifier,
    art: Painter? = null
) {
    val description = "Illustration of ${exercise.name}: ${exercise.focus}"
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            Image(art, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    Icons.Default.AccessibilityNew,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Exercise illustration",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
