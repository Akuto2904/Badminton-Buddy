package com.example.badmintonbuddy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val draftSaver = listSaver<PatternDraft?, String>(
    save = { it?.toSaved().orEmpty() },
    restore = { if (it.isEmpty()) null else PatternDraft.fromSaved(it) }
)

/** Creates a pattern, edits one of the player's own, or starts from a copy of a built-in one. */
@Composable
internal fun PatternBuilderScreen(target: PatternBuilderTarget, onBack: () -> Unit, onSaved: (DrillPattern) -> Unit) {
    val repository = DatabaseProvider.repository
    val editId = target.patternId.takeIf { !target.asCopy }
    var original by rememberSaveable(stateSaver = draftSaver) { mutableStateOf<PatternDraft?>(null) }
    var draft by rememberSaveable(stateSaver = draftSaver) { mutableStateOf<PatternDraft?>(null) }
    var missing by remember { mutableStateOf(false) }

    LaunchedEffect(target) {
        if (draft != null) return@LaunchedEffect
        val own = runCatching { repository?.patterns?.observeAll()?.first() }.getOrNull().orEmpty()
        val source = target.patternId?.let { id -> (own + BuiltInPatterns.ALL).firstOrNull { it.id == id } }
        if (target.patternId != null && source == null) {
            missing = true
            return@LaunchedEffect
        }
        val name = when {
            source == null -> ""
            target.asCopy -> PatternRules.uniqueName(source.name, (own + BuiltInPatterns.ALL).map { it.name })
            else -> source.name
        }
        val start = PatternDraft.of(name, source?.description.orEmpty(), source?.steps.orEmpty())
        original = start
        draft = start
    }

    val current = draft
    if (current == null) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppBackButton(onClick = onBack)
            if (missing) Text("This pattern no longer exists.")
        }
    } else {
        PatternBuilder(
            title = if (editId != null) "Edit pattern" else "New pattern",
            draft = current,
            changed = original?.sameContent(current) == false,
            onChange = { draft = it },
            onBack = onBack,
            onSave = {
                val patterns = repository?.patterns ?: error("App storage is not ready yet.")
                onSaved(patterns.save(editId, current.name, current.description, current.patternSteps))
            }
        )
    }
}

@Composable
private fun PatternBuilder(
    title: String,
    draft: PatternDraft,
    changed: Boolean,
    onChange: (PatternDraft) -> Unit,
    onBack: () -> Unit,
    onSave: suspend () -> Unit
) {
    val naming = cornerNaming()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }

    fun update(next: PatternDraft) {
        error = null
        playing = false
        onChange(next)
    }
    val leave = { if (changed) confirmDiscard = true else onBack() }

    // Takes Back before the app's own handler while there is something to lose.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = changed,
        onBackCompleted = { confirmDiscard = true }
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppBackButton(onClick = leave)
                Text(
                    title,
                    Modifier.padding(start = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item(key = "name") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { update(draft.withName(it)) },
                    label = { Text("Pattern name") },
                    supportingText = { Text("${draft.name.length} of ${PatternRules.MAX_NAME} characters") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { update(draft.withDescription(it)) },
                    label = { Text("Description (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item(key = "court") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tap a corner to add a step", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    PatternCourt(
                        steps = draft.patternSteps,
                        naming = naming,
                        canAdd = !draft.isFull && !playing,
                        playing = playing,
                        onFinished = { playing = false },
                        onAdd = { update(draft.add(it)) }
                    )
                    Text(
                        "${draft.steps.size} of ${PatternRules.MAX_STEPS} steps" + if (draft.isFull) ". That's the most a pattern can have." else "",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(onClick = { playing = !playing }, enabled = draft.steps.isNotEmpty()) {
                        Text(if (playing) "Stop preview" else "Preview")
                    }
                }
            }
        }
        item(key = "steps-title") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Steps", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Box {
                    OutlinedButton(onClick = { addMenuOpen = true }, enabled = !draft.isFull) { Text("Add step") }
                    DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                        CourtDirection.entries.forEach { corner ->
                            DropdownMenuItem(
                                text = { Text(naming.name(corner)) },
                                onClick = { addMenuOpen = false; update(draft.add(corner)) }
                            )
                        }
                    }
                }
                if (draft.steps.isEmpty()) Text("No steps yet.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        itemsIndexed(draft.steps, key = { _, step -> step.key }) { index, item ->
            StepRow(
                number = index + 1,
                count = draft.steps.size,
                step = item.step,
                naming = naming,
                onShot = { update(draft.setShot(index, it)) },
                onMove = { update(draft.move(index, it)) },
                onDelete = { update(draft.remove(index)) }
            )
        }
        item(key = "save") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let {
                    Text(
                        it,
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Button(
                    onClick = {
                        saving = true
                        scope.launch {
                            try {
                                onSave()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: IllegalArgumentException) {
                                error = e.message
                            } catch (e: Exception) {
                                logWarning("PatternBuilder", "Unable to save the pattern: $e")
                                error = "The pattern couldn't be saved. Try again."
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save pattern") }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard your changes?") },
            text = { Text("This pattern hasn't been saved.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }
}

/** The six corners as buttons, with the preview drawn over them. */
@Composable
private fun PatternCourt(
    steps: List<PatternStep>,
    naming: CornerNaming,
    canAdd: Boolean,
    playing: Boolean,
    onFinished: () -> Unit,
    onAdd: (CourtDirection) -> Unit
) {
    var shown by remember { mutableStateOf(-1) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        shown = -1
        if (!playing) return@LaunchedEffect
        // Long patterns play faster, so a preview stays under about 15 seconds.
        val stepMillis = (PREVIEW_MAX_MILLIS / steps.size).coerceIn(PREVIEW_MIN_STEP_MILLIS, PREVIEW_STEP_MILLIS)
        steps.indices.forEach { index ->
            progress.snapTo(0f)
            shown = index
            launch { progress.animateTo(1f, tween((stepMillis * 0.6f).toInt())) }
            delay(stepMillis.toLong())
        }
        onFinished()
    }
    val active = steps.getOrNull(shown).takeIf { playing }
    val colors = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "NET", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = colors.primary,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
        )
        Box {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CourtDirection.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { corner ->
                            val numbers = steps.mapIndexedNotNull { i, step -> (i + 1).takeIf { step.corner == corner } }
                            val used = if (numbers.isEmpty()) "not used yet" else "used in " +
                                (if (numbers.size == 1) "step " else "steps ") + numbers.joinToString(", ")
                            Surface(
                                onClick = { onAdd(corner) },
                                enabled = canAdd,
                                modifier = Modifier.weight(1f).heightIn(min = 72.dp)
                                    .semantics { contentDescription = "Add ${naming.name(corner)}, $used" },
                                shape = RoundedCornerShape(8.dp),
                                color = if (active?.corner == corner) colors.primaryContainer else colors.surface,
                                border = BorderStroke(1.dp, colors.outline)
                            ) {
                                Column(Modifier.padding(8.dp)) {
                                    Text(naming.name(corner), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        numbers.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (active != null) {
                Canvas(Modifier.matchParentSize()) {
                    fun spot(corner: CourtDirection?) = if (corner == null) Offset(size.width / 2, size.height / 2)
                        else Offset(size.width * (0.25f + 0.5f * corner.col), size.height * (corner.row + 0.5f) / 3f)
                    val from = spot(steps.getOrNull(shown - 1)?.corner)
                    val at = from + (spot(active.corner) - from) * progress.value
                    drawLine(colors.primary, from, at, strokeWidth = 4.dp.toPx())
                    drawCircle(colors.primary, radius = 12.dp.toPx(), center = at)
                }
            }
        }
        if (active != null) {
            Text(
                "${shown + 1}. ${naming.step(active.corner, active.shot)}",
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun StepRow(
    number: Int,
    count: Int,
    step: PatternStep,
    naming: CornerNaming,
    onShot: (ShotType?) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val corner = naming.name(step.corner)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("$number. $corner", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    val shot = step.shot?.label ?: "No shot"
                    TextButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.semantics { contentDescription = "Shot for step $number, $corner: $shot" }
                    ) { Text(shot) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        (listOf(null) + ShotType.forCorner(step.corner)).forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option?.label ?: "No shot") },
                                onClick = { menuOpen = false; onShot(option) }
                            )
                        }
                    }
                }
                IconButton(onClick = { onMove(-1) }, enabled = number > 1) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up step $number, $corner")
                }
                IconButton(onClick = { onMove(1) }, enabled = number < count) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down step $number, $corner")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete step $number, $corner")
                }
            }
        }
    }
}

private const val PREVIEW_STEP_MILLIS = 800
private const val PREVIEW_MIN_STEP_MILLIS = 250
private const val PREVIEW_MAX_MILLIS = 15_000
