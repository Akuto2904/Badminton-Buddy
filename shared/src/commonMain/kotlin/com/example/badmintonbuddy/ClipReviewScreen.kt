package com.example.badmintonbuddy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val STILL_WARNING =
    "This makes an unencrypted picture of the frame and its drawings. Anyone you share it with can see it, " +
        "keep it and pass it on. The video itself stays encrypted in the app."

/**
 * Plays one clip with the review tools: slow motion, frame steps, fine scrubbing, an A–B loop, mirroring,
 * drawings, notes and "Share still". [onReviewChange] is called with every change to save.
 */
@Composable
internal fun ClipReviewScreen(
    clip: PracticeClip,
    onReviewChange: (ClipReview) -> Unit,
    /** Shown above the tools, e.g. when saving failed. */
    message: String?,
    header: @Composable () -> Unit,
    /** Compare, rename and delete: whatever isn't about the video itself. */
    footer: @Composable ColumnScope.() -> Unit
) {
    val player = rememberClipPlayer(clip.id)
    val stored = remember(clip.id) { ClipReviewCodec.decode(clip.review) }
    val latestOnReviewChange by rememberUpdatedState(onReviewChange)
    var review by remember(clip.id) { mutableStateOf((stored as? StoredReview.Ready)?.review ?: ClipReview()) }
    val editor = remember(clip.id) {
        ReviewEditor(review) {
            review = it
            latestOnReviewChange(it)
        }
    }

    var speed by rememberSaveable(clip.id) { mutableStateOf(ClipSpeed.NORMAL) }
    var mirrored by rememberSaveable(clip.id) { mutableStateOf(false) }
    var loop by remember(clip.id) { mutableStateOf(LoopRange()) }
    var tool by remember(clip.id) { mutableStateOf<DrawTool?>(null) }
    var colour by rememberSaveable { mutableStateOf(DrawColour.YELLOW) }
    var toolMessage by remember(clip.id) { mutableStateOf<String?>(null) }

    val highContrast by SettingsRepository.highContrastMode.collectAsState()
    val style = remember(highContrast) { ClipDrawingStyle(highContrast) }
    val textMeasurer = rememberTextMeasurer()
    val frame = player.frameDurationUs

    LaunchedEffect(player, speed) { player.setSpeed(speed.factor) }
    LaunchedEffect(player, player.playing, player.ended, loop) {
        if (player.ended && loop.isActive) {
            loop.restartFrom(player.durationUs, ended = true)?.let(player::seekTo)
            player.play()
        }
        while (player.playing && loop.isActive) {
            withFrameNanos { }
            // Waits out the last jump, whose position may not be reported yet.
            if (player.settled) loop.restartFrom(player.positionUs())?.let(player::seekTo)
        }
    }

    val shapes = review.shapesAt(player.frameUs, frame)

    VideoWithControls(
        videoShare = if (tool != null) 0.6f else 0.45f,
        header = header,
        video = { modifier ->
            FittedVideo(
                player, mirrored,
                description = "Video" + (if (mirrored) ", mirrored" else "") +
                    if (shapes.isEmpty()) "" else ". ${countOf(shapes.size, "drawing")} on this frame",
                modifier = modifier
            ) {
                DrawingOverlay(
                    shapes = shapes, tool = tool, colour = colour, style = style, mirrored = mirrored,
                    textMeasurer = textMeasurer,
                    onStart = { if (player.playing) player.pause() },
                    onShape = { shape ->
                        toolMessage = if (editor.addShape(player.frameUs, frame, shape)) null
                        else "This clip is full: it already has ${ClipReviewRules.MAX_SHAPES} shapes."
                    }
                )
            }
        }
    ) {
        message?.let { StatusText(it) }
        if (player.error == null) {
            PlaybackSection(
                player = player,
                speed = speed, onSpeed = { speed = it },
                loop = loop, onLoop = { loop = it },
                mirrored = mirrored, onMirrored = { mirrored = it }
            )
        }
        when (stored) {
            is StoredReview.Locked -> StatusText(stored.message)
            is StoredReview.Ready -> if (player.ready) {
                DrawSection(
                    tool = tool,
                    onTool = {
                        if (it != null) player.pause()
                        tool = it
                    },
                    colour = colour, onColour = { colour = it }, style = style,
                    canUndo = editor.canUndo(player.frameUs, frame),
                    onUndo = { editor.undo(player.frameUs, frame)?.let { at -> if (!FrameTiming.sameFrame(at, player.frameUs, frame)) player.seekTo(at) } },
                    canClear = shapes.isNotEmpty(),
                    onClear = { editor.clearFrame(player.frameUs, frame) },
                    message = toolMessage
                )
                NotesSection(player, review, editor)
            }
        }
        if (player.ready && player.error == null) {
            ShareStillSection(player, shapes, style, mirrored, textMeasurer)
        }
        footer()
    }
}

@Composable
private fun StatusText(text: String) {
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun PlaybackSection(
    player: ClipPlayer,
    speed: ClipSpeed,
    onSpeed: (ClipSpeed) -> Unit,
    loop: LoopRange,
    onLoop: (LoopRange) -> Unit,
    mirrored: Boolean,
    onMirrored: (Boolean) -> Unit
) {
    val at = player.frameUs
    val enabled = player.ready
    ControlSection("Playback") {
        TransportRow(
            playing = player.playing, enabled = enabled,
            onPlayPause = {
                if (player.playing) {
                    player.pause()
                } else {
                    // Pressing Play past the end of a loop starts the loop again.
                    loop.restartFrom(player.positionUs())?.let(player::seekTo)
                    player.play()
                }
            },
            onStep = player::step
        )
        Text(
            "${FrameTiming.formatTime(at)} of ${FrameTiming.formatTime(player.durationUs)}, " +
                "frame ${FrameTiming.frameNumber(at, player.frameRate)}",
            // Read out after a step, but not on every frame while playing.
            Modifier.semantics {
                if (!player.playing) liveRegion = LiveRegionMode.Polite
                contentDescription = "${FrameTiming.spokenTime(at)}, frame ${FrameTiming.frameNumber(at, player.frameRate)}"
            },
            style = MaterialTheme.typography.bodyLarge
        )
        ScrubBar(
            positionUs = at, startUs = 0, endUs = player.durationUs, enabled = enabled,
            label = "Position in the video", positionText = FrameTiming.spokenTime(at),
            onStart = player::beginScrub, onSeek = player::seekTo, onEnd = player::endScrub
        )
        FineScrub(player, enabled)
        SpeedPicker(speed, onSpeed)
        Text(
            if (speed == ClipSpeed.NORMAL) "Sound plays at 1× only." else "Sound is off below 1×.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ToggleRow("Mirror (flip left and right)", mirrored, onMirrored)
        HorizontalDivider()
        Text(
            when {
                loop.isActive -> "Looping ${FrameTiming.formatTime(loop.aUs!!)} to ${FrameTiming.formatTime(loop.bUs!!)}"
                loop.aUs != null -> "Loop starts at ${FrameTiming.formatTime(loop.aUs)}. Now set the end (B)."
                loop.bUs != null -> "Loop ends at ${FrameTiming.formatTime(loop.bUs)}. Now set the start (A)."
                else -> "Loop part of the video: set a start (A) and an end (B)."
            },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val even = Modifier.weight(1f)
            val padding = PaddingValues(horizontal = 4.dp)
            ControlButton(
                "Set A", { onLoop(loop.withStart(player.frameUs)) }, enabled,
                spoken = "Set loop start here", modifier = even, padding = padding
            )
            ControlButton(
                "Set B", { onLoop(loop.withEnd(player.frameUs)) }, enabled,
                spoken = "Set loop end here", modifier = even, padding = padding
            )
            ControlButton("Clear loop", { onLoop(LoopRange()) }, loop != LoopRange(), modifier = even, padding = padding)
        }
    }
}

/** [FineScrubStrip] moving [player] by whole frames from where the drag began. */
@Composable
internal fun FineScrub(player: ClipPlayer, enabled: Boolean) {
    var from by remember(player) { mutableStateOf(0L) }
    FineScrubStrip(
        enabled = enabled,
        onStart = {
            player.pause()
            from = player.frameUs
            player.beginScrub()
        },
        onFrames = { player.seekTo(from + it * player.frameDurationUs) },
        onEnd = player::endScrub
    )
}

/** Shows the saved shapes and, with a tool chosen, turns touches into new ones. */
@Composable
private fun DrawingOverlay(
    shapes: List<ClipShape>,
    tool: DrawTool?,
    colour: DrawColour,
    style: ClipDrawingStyle,
    mirrored: Boolean,
    textMeasurer: TextMeasurer,
    onStart: () -> Unit,
    onShape: (ClipShape) -> Unit
) {
    // The shape being drawn. Switching tool drops a half-finished one.
    var current by remember(tool) { mutableStateOf<List<FramePoint>>(emptyList()) }
    val latestColour by rememberUpdatedState(colour)
    val latestOnStart by rememberUpdatedState(onStart)
    val latestOnShape by rememberUpdatedState(onShape)

    val input = if (tool == null) Modifier else Modifier.pointerInput(tool, mirrored) {
        fun finish() {
            ClipReviewRules.shapeFrom(tool, latestColour, current)?.let(latestOnShape)
            current = emptyList()
        }
        if (tool == DrawTool.ANGLE) {
            detectTapGestures { position ->
                if (current.isEmpty()) latestOnStart()
                current = current + position.toFramePoint(size, mirrored)
                if (current.size == 3) finish()
            }
        } else {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                latestOnStart()
                val start = down.position.toFramePoint(size, mirrored)
                current = listOf(start)
                val completed = drag(down.id) { change ->
                    val point = change.position.toFramePoint(size, mirrored)
                    current = if (tool == DrawTool.FREEHAND) current + point else listOf(start, point)
                    change.consume()
                }
                if (completed) finish() else current = emptyList()
            }
        }
    }
    Canvas(Modifier.fillMaxSize().then(input)) {
        drawClipShapes(shapes, style, mirrored, textMeasurer)
        if (tool != null) drawClipShape(tool, current, style.color(colour), style, mirrored, textMeasurer)
    }
}

private fun Offset.toFramePoint(size: IntSize, mirrored: Boolean): FramePoint =
    FramePoint(x / size.width.coerceAtLeast(1), y / size.height.coerceAtLeast(1)).mirroredIf(mirrored)

@Composable
private fun DrawSection(
    tool: DrawTool?,
    onTool: (DrawTool?) -> Unit,
    colour: DrawColour,
    onColour: (DrawColour) -> Unit,
    style: ClipDrawingStyle,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canClear: Boolean,
    onClear: () -> Unit,
    message: String?
) {
    ControlSection("Draw on this frame") {
        Text(
            tool?.hint ?: "Pick a tool. Drawings belong to the frame you draw them on and are saved as you go.",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            // Keeps the buttons still when a shorter hint replaces a longer one.
            minLines = 2
        )
        ControlRow {
            DrawTool.entries.forEach { option ->
                ChoiceButton(option.label, option == tool, { onTool(option) }, spoken = "${option.label} tool")
            }
            if (tool != null) ControlButton("Stop drawing", { onTool(null) })
        }
        if (tool != null) {
            ControlRow {
                DrawColour.entries.forEach { option ->
                    ChoiceButton(option.label, option == colour, { onColour(option) }, dot = style.color(option))
                }
            }
        }
        message?.let { StatusText(it) }
        ControlRow {
            ControlButton("Undo", onUndo, canUndo, spoken = "Undo last drawing change")
            ControlButton("Clear frame", onClear, canClear, spoken = "Clear all drawings on this frame")
        }
    }
}

/** Which note the text box is open for. */
private data class NoteDraft(val id: Long?, val atUs: Long, val text: String)

@Composable
private fun NotesSection(player: ClipPlayer, review: ClipReview, editor: ReviewEditor) {
    var draft by remember { mutableStateOf<NoteDraft?>(null) }
    ControlSection("Notes and drawings") {
        ControlButton(
            "Add a note at ${FrameTiming.formatTime(player.frameUs)}",
            {
                player.pause()
                draft = NoteDraft(null, player.frameUs, "")
            },
            enabled = review.notes.size < ClipReviewRules.MAX_NOTES,
            spoken = "Add a note at ${FrameTiming.spokenTime(player.frameUs)}"
        )
        if (review.isEmpty) {
            Text(
                "Notes and drawings you add are listed here, so you can jump back to them.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val open: (Long) -> Unit = {
            player.pause()
            player.seekTo(it)
        }
        review.drawings.forEach { drawing ->
            MarkRow(drawing.frameUs, countOf(drawing.shapes.size, "shape") + " drawn", open)
        }
        review.notes.forEach { note ->
            MarkRow(note.atUs, note.text, open) {
                TextButton(
                    { draft = NoteDraft(note.id, note.atUs, note.text) },
                    Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Edit note: ${note.text}" }
                ) { Text("Edit") }
            }
        }
    }
    draft?.let { open ->
        NoteDialog(
            draft = open,
            onDismiss = { draft = null },
            onSave = { text ->
                if (open.id == null) editor.addNote(open.atUs, text) else editor.editNote(open.id, text)
                draft = null
            },
            onDelete = open.id?.let { id ->
                {
                    editor.deleteNote(id)
                    draft = null
                }
            }
        )
    }
}

@Composable
private fun MarkRow(atUs: Long, text: String, onOpen: (Long) -> Unit, action: (@Composable () -> Unit)? = null) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        ControlRow {
            TextButton(
                { onOpen(atUs) },
                Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Go to ${FrameTiming.spokenTime(atUs)}: $text" }
            ) { Text("Go to ${FrameTiming.formatTime(atUs)}", fontWeight = FontWeight.Bold) }
            action?.invoke()
        }
    }
}

@Composable
private fun NoteDialog(draft: NoteDraft, onDismiss: () -> Unit, onSave: (String) -> Unit, onDelete: (() -> Unit)?) {
    var text by rememberSaveable(draft) { mutableStateOf(draft.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Note at ${FrameTiming.formatTime(draft.atUs)}") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(ClipReviewRules.MAX_NOTE_LENGTH) },
                label = { Text("What do you see?") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
        },
        confirmButton = { TextButton({ onSave(text) }, enabled = text.isNotBlank()) { Text("Save") } },
        dismissButton = {
            if (onDelete != null) TextButton(onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            TextButton(onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ShareStillSection(
    player: ClipPlayer,
    shapes: List<ClipShape>,
    style: ClipDrawingStyle,
    mirrored: Boolean,
    textMeasurer: TextMeasurer
) {
    val share = rememberStillSharer()
    val scope = rememberCoroutineScope()
    val latestShapes by rememberUpdatedState(shapes)
    var confirming by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    ControlSection("Share still") {
        Text("Share this frame, with its drawings, as a picture.", style = MaterialTheme.typography.bodyMedium)
        ControlButton(if (working) "Preparing…" else "Share still", {
            player.pause()
            problem = null
            confirming = true
        }, enabled = !working)
        problem?.let { StatusText(it) }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Share an unencrypted picture?") },
            text = { Text(STILL_WARNING) },
            confirmButton = {
                TextButton({
                    confirming = false
                    working = true
                    scope.launch {
                        // Lets a step or pause just before this finish drawing its frame.
                        delay(100)
                        val picture = player.captureFrame()
                        problem = if (picture == null) "Couldn't capture this frame. Try again in a moment."
                        else share(composeStill(picture, latestShapes, style, mirrored, textMeasurer))
                        working = false
                    }
                }) { Text("Share") }
            },
            dismissButton = { TextButton({ confirming = false }) { Text("Cancel") } }
        )
    }
}

internal fun countOf(count: Int, noun: String): String = "$count $noun" + if (count == 1) "" else "s"
