package com.example.badmintonbuddy

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private enum class CompareLayout(val label: String) {
    SIDE_BY_SIDE("Side by side"), STACKED("Stacked"), IN_TURN("One after the other")
}

private const val CANT_PAIR = "This phone can't play both clips at once, so they play one after the other."

/** The choices made for each of the two clips. */
private data class CompareSide(
    val clip: PracticeClip,
    val name: String,
    val mirrored: Boolean,
    val onMirrored: (Boolean) -> Unit,
    val syncUs: Long?,
    val onSync: (Long?) -> Unit,
    val durationUs: Long,
    val onDuration: (Long) -> Unit
)

/**
 * Two clips lined up on a sync point each and played locked together. Where the phone can't decode two
 * videos at once, the same stretch of each plays one after the other instead.
 */
@Composable
internal fun ClipCompareScreen(first: PracticeClip, second: PracticeClip, onClose: () -> Unit) {
    val canPair = remember { canPlayTwoClips() }
    var layout by rememberSaveable { mutableStateOf(if (canPair) CompareLayout.SIDE_BY_SIDE else CompareLayout.IN_TURN) }
    var notice by rememberSaveable { mutableStateOf(if (canPair) null else CANT_PAIR) }
    var speed by rememberSaveable { mutableStateOf(ClipSpeed.NORMAL) }
    var repeat by rememberSaveable { mutableStateOf(true) }

    @Composable
    fun side(clip: PracticeClip, name: String): CompareSide {
        var mirrored by rememberSaveable(clip.id) { mutableStateOf(false) }
        var syncUs by rememberSaveable(clip.id) { mutableStateOf<Long?>(null) }
        var durationUs by rememberSaveable(clip.id) { mutableStateOf(0L) }
        return CompareSide(clip, name, mirrored, { mirrored = it }, syncUs, { syncUs = it }, durationUs, { durationUs = it })
    }
    val a = side(first, "First clip")
    val b = side(second, "Second clip")
    val plan = if (a.syncUs != null && b.syncUs != null && a.durationUs > 0 && b.durationUs > 0) {
        SyncPlan(a.syncUs, b.syncUs, a.durationUs, b.durationUs)
    } else null

    val header: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppBackButton(onClick = onClose)
            Text(
                "Compare clips", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
            )
        }
    }
    val options: @Composable ColumnScope.(ComparePlayback?) -> Unit = { playback ->
        if (playback != null) SharedControls(playback, speed, { speed = it }, repeat, { repeat = it })
        ControlSection("Mirror") {
            Text(
                "Flip one clip to compare a left-handed player with a right-handed one.",
                style = MaterialTheme.typography.bodyMedium
            )
            listOf(a, b).forEach { ToggleRow("Mirror ${it.name.lowercase()}", it.mirrored, it.onMirrored) }
        }
        ControlSection("Layout") {
            ControlRow {
                CompareLayout.entries.forEach { option ->
                    ChoiceButton(option.label, option == layout, {
                        layout = option
                        notice = null
                    })
                }
            }
        }
        if (playback != null) {
            ControlButton("Change sync points", {
                a.onSync(null)
                b.onSync(null)
            })
        }
    }

    if (layout == CompareLayout.IN_TURN) {
        InTurn(a, b, plan, speed, repeat, notice, header, options)
    } else {
        Together(
            a, b, plan, speed, repeat, stacked = layout == CompareLayout.STACKED, notice, header, options,
            onCantPair = {
                layout = CompareLayout.IN_TURN
                notice = CANT_PAIR
            }
        )
    }
}

@Composable
private fun Together(
    a: CompareSide,
    b: CompareSide,
    plan: SyncPlan?,
    speed: ClipSpeed,
    repeat: Boolean,
    stacked: Boolean,
    notice: String?,
    header: @Composable () -> Unit,
    options: @Composable ColumnScope.(ComparePlayback?) -> Unit,
    onCantPair: () -> Unit
) {
    val playerA = rememberClipPlayer(a.clip.id, paired = true)
    val playerB = rememberClipPlayer(b.clip.id, paired = true)
    LearnDuration(playerA, a)
    LearnDuration(playerB, b)
    LaunchedEffect(playerA.decoderFailed, playerB.decoderFailed) {
        if (playerA.decoderFailed || playerB.decoderFailed) onCantPair()
    }
    val ready = playerA.ready && playerB.ready
    val playback = remember(playerA, playerB, plan, ready) {
        if (plan != null && ready) PairedPlayback(playerA, playerB, plan) else null
    }
    RunPlayback(playback, speed, repeat)
    LaunchedEffect(playback) { playback?.seekTo(0) }

    VideoWithControls(
        videoShare = if (stacked) 0.58f else 0.42f,
        scroll = rememberControlsScroll(plan),
        header = header,
        video = { modifier ->
            if (stacked) {
                Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ComparePane(a, playerA, Modifier.weight(1f).fillMaxWidth())
                    ComparePane(b, playerB, Modifier.weight(1f).fillMaxWidth())
                }
            } else {
                Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ComparePane(a, playerA, Modifier.weight(1f))
                    ComparePane(b, playerB, Modifier.weight(1f))
                }
            }
        }
    ) {
        Notice(notice)
        if (playerA.struggling || playerB.struggling || playback?.struggling == true) {
            Text(
                "These clips are too heavy for this phone to play together smoothly. Try “One after the other” under Layout.",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium
            )
        }
        if (plan == null) {
            SyncIntro()
            SyncSetter(a, playerA)
            SyncSetter(b, playerB)
        }
        options(playback)
    }
}

@Composable
private fun InTurn(
    a: CompareSide,
    b: CompareSide,
    plan: SyncPlan?,
    speed: ClipSpeed,
    repeat: Boolean,
    notice: String?,
    header: @Composable () -> Unit,
    options: @Composable ColumnScope.(ComparePlayback?) -> Unit
) {
    // Used until both sync points are set; after that the playback decides which clip shows.
    var settingFirst by rememberSaveable { mutableStateOf(true) }
    val playback = remember(plan) { plan?.let { SequentialPlayback(it) } }
    val showingFirst = playback?.showingFirst ?: settingFirst
    val side = if (showingFirst) a else b
    val player = key(side.clip.id) { rememberClipPlayer(side.clip.id, paired = true) }
    LearnDuration(player, side)
    RunPlayback(playback, speed, repeat)
    LaunchedEffect(playback, player) { playback?.show(player) }
    LaunchedEffect(playback, player, player.ready) { if (player.ready) playback?.onLoaded() }

    VideoWithControls(
        videoShare = 0.42f,
        scroll = rememberControlsScroll(plan),
        header = header,
        video = { modifier -> ComparePane(side, player, modifier) }
    ) {
        Notice(notice)
        ControlSection("Clip on screen") {
            ControlRow {
                listOf(a, b).forEach { option ->
                    ChoiceButton(option.name, option === side, {
                        settingFirst = option === a
                        playback?.showClip(option === a)
                    })
                }
            }
        }
        if (plan == null) {
            SyncIntro()
            SyncSetter(side, player)
        }
        options(playback)
    }
}

/** Goes back to the top when the sync controls give way to the playback controls, or the reverse. */
@Composable
private fun rememberControlsScroll(plan: SyncPlan?): ScrollState {
    val scroll = rememberScrollState()
    var hadPlan by rememberSaveable { mutableStateOf(plan != null) }
    LaunchedEffect(plan != null) {
        if (hadPlan != (plan != null)) scroll.scrollTo(0)
        hadPlan = plan != null
    }
    return scroll
}

@Composable
private fun LearnDuration(player: ClipPlayer, side: CompareSide) {
    LaunchedEffect(player, player.durationUs) { if (player.durationUs > 0) side.onDuration(player.durationUs) }
}

/** Applies the shared settings and drives [playback] once per screen refresh while it plays. */
@Composable
private fun RunPlayback(playback: ComparePlayback?, speed: ClipSpeed, repeat: Boolean) {
    if (playback == null) return
    LaunchedEffect(playback, speed) { playback.changeSpeed(speed.factor) }
    LaunchedEffect(playback, repeat) { playback.repeat = repeat }
    LaunchedEffect(playback, playback.playing) {
        while (playback.playing) withFrameNanos { playback.tick() }
    }
}

@Composable
private fun Notice(text: String?) {
    if (text == null) return
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun ComparePane(side: CompareSide, player: ClipPlayer, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(side.clip.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FittedVideo(
            player, side.mirrored,
            description = "${side.name}, ${side.clip.title}" + if (side.mirrored) ", mirrored" else "",
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
        )
    }
}

@Composable
private fun SyncIntro() {
    Text(
        "Find the same moment in each clip, such as the racket meeting the shuttle, and set it as the sync " +
            "point. The clips then play lined up on it.",
        style = MaterialTheme.typography.bodyLarge
    )
}

@Composable
private fun SyncSetter(side: CompareSide, player: ClipPlayer) {
    val enabled = player.ready && player.error == null
    ControlSection("${side.name}: ${side.clip.title}") {
        TransportRow(
            playing = player.playing, enabled = enabled,
            onPlayPause = { if (player.playing) player.pause() else player.play() },
            onStep = player::step
        )
        ScrubBar(
            positionUs = player.frameUs, startUs = 0, endUs = player.durationUs, enabled = enabled,
            label = "Position in ${side.name.lowercase()}", positionText = FrameTiming.spokenTime(player.frameUs),
            onStart = player::beginScrub, onSeek = player::seekTo, onEnd = player::endScrub
        )
        FineScrub(player, enabled)
        Text(
            if (side.syncUs == null) "No sync point yet. Now at ${FrameTiming.formatTime(player.frameUs)}."
            else "Sync point: ${FrameTiming.formatTime(side.syncUs)}",
            Modifier.semantics { if (side.syncUs != null) liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge
        )
        ControlButton(
            "Set sync point here",
            {
                player.pause()
                side.onSync(player.frameUs)
            },
            enabled, spoken = "Set sync point here for ${side.name.lowercase()}", primary = side.syncUs == null
        )
    }
}

@Composable
private fun SharedControls(
    playback: ComparePlayback,
    speed: ClipSpeed,
    onSpeed: (ClipSpeed) -> Unit,
    repeat: Boolean,
    onRepeat: (Boolean) -> Unit
) {
    val at = playback.timelineUs
    ControlSection("Playback") {
        TransportRow(
            playing = playback.playing, enabled = true,
            onPlayPause = { if (playback.playing) playback.pause() else playback.play() },
            onStep = playback::step
        )
        Text(
            fromSyncPoint(at, FrameTiming::formatTime),
            Modifier.semantics {
                if (!playback.playing) liveRegion = LiveRegionMode.Polite
                contentDescription = fromSyncPoint(at, FrameTiming::spokenTime)
            },
            style = MaterialTheme.typography.bodyLarge
        )
        ScrubBar(
            positionUs = at, startUs = playback.plan.startUs, endUs = playback.plan.endUs, enabled = true,
            label = "Position in both clips", positionText = fromSyncPoint(at, FrameTiming::spokenTime),
            onStart = playback::beginScrub, onSeek = playback::seekTo, onEnd = playback::endScrub
        )
        var from by remember(playback) { mutableStateOf(0L) }
        FineScrubStrip(
            enabled = true,
            onStart = {
                playback.beginScrub()
                from = playback.timelineUs
            },
            onFrames = { playback.seekTo(from + it * playback.stepUs) },
            onEnd = playback::endScrub
        )
        SpeedPicker(speed, onSpeed)
        ToggleRow("Repeat", repeat, onRepeat)
        Text(
            "Comparisons play without sound.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** "0:00.400 before the sync point". */
internal fun fromSyncPoint(timelineUs: Long, format: (Long) -> String): String = when {
    timelineUs < 0 -> "${format(-timelineUs)} before the sync point"
    timelineUs > 0 -> "${format(timelineUs)} after the sync point"
    else -> "At the sync point"
}

/** Lists the other clips to compare with. */
@Composable
internal fun ComparePickerDialog(clips: List<PracticeClip>, onPick: (PracticeClip) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compare with") },
        text = {
            LazyColumn {
                items(clips, key = { it.id }) { clip ->
                    TextButton({ onPick(clip) }, Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(clip.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(clipSubtitle(clip), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}
