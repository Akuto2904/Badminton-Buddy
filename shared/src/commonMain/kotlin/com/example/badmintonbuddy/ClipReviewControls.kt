package com.example.badmintonbuddy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Tall enough to hit easily while holding a racket in the other hand. */
private val CONTROL_HEIGHT = 56.dp

/**
 * Video pinned in view with its controls scrolling below it, or beside it when the window is wide.
 * [videoShare] is the part of the height the video may take when stacked.
 */
@Composable
internal fun VideoWithControls(
    videoShare: Float,
    scroll: ScrollState = rememberScrollState(),
    header: @Composable () -> Unit,
    video: @Composable (Modifier) -> Unit,
    controls: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        if (wide) {
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                video(Modifier.weight(1.3f).fillMaxHeight().padding(vertical = 12.dp))
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    header()
                    controls()
                }
            }
        } else {
            val videoHeight = maxHeight * videoShare
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Box(Modifier.padding(vertical = 12.dp)) { header() }
                video(Modifier.fillMaxWidth().heightIn(max = videoHeight))
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) { controls() }
            }
        }
    }
}

/** The clip at its own shape, as large as fits, with [overlay] exactly covering the picture. */
@Composable
internal fun FittedVideo(
    player: ClipPlayer,
    mirrored: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val aspect = player.aspect.coerceIn(0.3f, 4f)
        val width = minOf(maxWidth, maxHeight * aspect)
        Box(
            Modifier.size(width, width / aspect).background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            ClipVideoSurface(player, mirrored, Modifier.fillMaxSize().semantics { contentDescription = description })
            val error = player.error
            when {
                error != null -> Text(error, color = Color.White, modifier = Modifier.padding(16.dp))
                !player.ready -> CircularProgressIndicator(color = Color.White)
                else -> overlay()
            }
        }
    }
}

@Composable
internal fun ControlSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
internal fun ControlRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

/** A large labelled button; [spoken] replaces [label] for TalkBack where the label is short. */
@Composable
internal fun ControlButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    spoken: String? = null,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    padding: PaddingValues = ButtonDefaults.ContentPadding,
    icon: (@Composable () -> Unit)? = null
) {
    val sized = modifier.heightIn(min = CONTROL_HEIGHT)
        .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
    val content: @Composable () -> Unit = {
        icon?.invoke()
        Text(label, Modifier.padding(start = if (icon != null) 6.dp else 0.dp), textAlign = TextAlign.Center)
    }
    if (primary) {
        Button(onClick, sized, enabled, contentPadding = padding) { content() }
    } else {
        OutlinedButton(onClick, sized, enabled, contentPadding = padding) { content() }
    }
}

/** One of a set where exactly one is chosen; filled when it is. */
@Composable
internal fun ChoiceButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    spoken: String = label,
    dot: Color? = null,
    modifier: Modifier = Modifier,
    padding: PaddingValues = ButtonDefaults.ContentPadding
) {
    val sized = modifier.heightIn(min = CONTROL_HEIGHT).semantics {
        role = Role.RadioButton
        this.selected = selected
        contentDescription = spoken
    }
    val content: @Composable () -> Unit = {
        if (dot != null) {
            // Black ring, so the colour shows on any button background, as the drawings do on any video.
            Box(Modifier.size(18.dp).background(ClipDrawingStyle.EDGE, CircleShape).padding(2.dp).background(dot, CircleShape))
        }
        Text(label, Modifier.padding(start = if (dot != null) 8.dp else 0.dp))
    }
    if (selected) {
        Button(onClick, sized, contentPadding = padding) { content() }
    } else {
        OutlinedButton(onClick, sized, contentPadding = padding) { content() }
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = CONTROL_HEIGHT)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Play/Pause between one-frame steps. */
@Composable
internal fun TransportRow(playing: Boolean, enabled: Boolean, onPlayPause: () -> Unit, onStep: (forward: Boolean) -> Unit) {
    // Always one row, so the buttons stay in the same place; at large text sizes their labels wrap instead.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val share = Modifier.weight(1f)
        val padding = PaddingValues(horizontal = 8.dp)
        ControlButton("−1 frame", { onStep(false) }, enabled, "Back one frame", modifier = share, padding = padding)
        ControlButton(
            if (playing) "Pause" else "Play", onPlayPause, enabled, primary = true, modifier = share, padding = padding,
            icon = { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null) }
        )
        ControlButton("+1 frame", { onStep(true) }, enabled, "Forward one frame", modifier = share, padding = padding)
    }
}

@Composable
internal fun SpeedPicker(speed: ClipSpeed, onSpeed: (ClipSpeed) -> Unit) {
    // A live region, so TalkBack says the new speed when it changes.
    Text(
        "Speed: ${speed.label}",
        Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = "Playing at ${speed.spoken}"
        },
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ClipSpeed.entries.forEach { option ->
            ChoiceButton(
                option.label, option == speed, { onSpeed(option) }, spoken = option.spoken,
                modifier = Modifier.weight(1f), padding = PaddingValues(horizontal = 4.dp)
            )
        }
    }
}

/**
 * Seek bar over [startUs]..[endUs]. While it is dragged the thumb follows the finger, not the video,
 * which may be a frame or two behind.
 */
@Composable
internal fun ScrubBar(
    positionUs: Long,
    startUs: Long,
    endUs: Long,
    enabled: Boolean,
    label: String,
    positionText: String,
    onStart: () -> Unit,
    onSeek: (Long) -> Unit,
    onEnd: () -> Unit
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val length = (endUs - startUs).coerceAtLeast(1)
    Slider(
        value = dragged ?: ((positionUs - startUs).toFloat() / length).coerceIn(0f, 1f),
        onValueChange = { fraction ->
            if (dragged == null) onStart()
            dragged = fraction
            onSeek(startUs + (fraction.toDouble() * length).toLong())
        },
        onValueChangeFinished = {
            if (dragged != null) onEnd()
            dragged = null
        },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = label
            stateDescription = positionText
        }
    )
}

/**
 * Ruler dragged left or right to move one frame per notch, for finding an exact moment. Hidden from
 * TalkBack, where the one-frame buttons do the same job.
 */
@Composable
internal fun FineScrubStrip(
    enabled: Boolean,
    onStart: () -> Unit,
    /** Whole frames moved since [onStart]; dragging right goes forward. */
    onFrames: (Int) -> Unit,
    onEnd: () -> Unit
) {
    val notch = with(LocalDensity.current) { 14.dp.toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    var frames by remember { mutableStateOf(0) }
    val latestOnFrames by rememberUpdatedState(onFrames)
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val marker = MaterialTheme.colorScheme.primary
    Column(Modifier.clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Fine scrub: drag right to go forward, left to go back. One notch is one frame.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Canvas(
            Modifier.fillMaxWidth().height(CONTROL_HEIGHT)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = enabled,
                    state = rememberDraggableState { delta ->
                        offset += delta
                        val moved = FrameTiming.framesForDrag(offset, notch)
                        if (moved != frames) {
                            frames = moved
                            latestOnFrames(moved)
                        }
                    },
                    onDragStarted = {
                        offset = 0f
                        frames = 0
                        onStart()
                    },
                    onDragStopped = { onEnd() }
                )
        ) {
            var x = (size.width / 2 + offset) % notch
            if (x < 0) x += notch
            while (x < size.width) {
                drawLine(line, Offset(x, size.height * 0.3f), Offset(x, size.height * 0.7f), strokeWidth = 2.dp.toPx())
                x += notch
            }
            drawLine(
                marker, Offset(size.width / 2, size.height * 0.1f), Offset(size.width / 2, size.height * 0.9f),
                strokeWidth = 4.dp.toPx()
            )
        }
    }
}
