package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp

/** Shorter than this and wider than tall is a phone on its side. */
private val PHONE_ON_ITS_SIDE = 480.dp

/** Whether the scoreboard fills the screen: when the phone is on its side, or when the player asks. */
internal class FullScoreboardState(
    val isOpen: Boolean,
    /** Asked for by hand, so the screen has to be turned too. */
    val turnScreen: Boolean,
    val open: () -> Unit,
    val close: () -> Unit
)

/** [width] and [height] are the room the screen has. */
@Composable
internal fun rememberFullScoreboardState(width: Dp, height: Dp): FullScoreboardState {
    // Without the keyboard, which makes an upright phone's screen short too.
    val density = LocalDensity.current
    val fullHeight = height + with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val sideways = width > fullHeight && fullHeight < PHONE_ON_ITS_SIDE
    var asked by rememberSaveable { mutableStateOf(false) }
    // Closed while the phone was on its side: it stays closed until the phone has been upright again.
    var closed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sideways) { if (!sideways) closed = false }
    return FullScoreboardState(
        isOpen = asked || (sideways && !closed),
        turnScreen = asked,
        open = {
            asked = true
            closed = false
        },
        close = {
            asked = false
            closed = sideways
        }
    )
}

/**
 * The score as large as the screen allows, to read from the side of the court. Each half adds a point
 * when tapped. Side A stays on the left, or on top when the screen is upright.
 */
@Composable
internal fun FullScoreboard(
    viewModel: ScorekeepingViewModel,
    voice: VoiceScoringController,
    prompt: MatchPrompt?,
    onClose: () -> Unit
) {
    val score = viewModel.score
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val halves = @Composable { modifier: Modifier ->
                Side.entries.forEach { side ->
                    ScoreHalf(side, viewModel.names.team(side, score.config.matchType), score, modifier) { viewModel.addPoint(side) }
                }
            }
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { halves(Modifier.weight(1f)) }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) { halves(Modifier.weight(1f)) }
            }
        }
        if (prompt != null) MatchPromptBanner(prompt, onDismiss = viewModel::dismissPrompt)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = viewModel::undo, enabled = viewModel.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Undo", Modifier.padding(start = 8.dp))
            }
            if (voice.enabled) {
                Icon(Icons.Default.Mic, contentDescription = "Voice scoring is on", tint = MaterialTheme.colorScheme.primary)
            }
            Status(score, viewModel.names, voice.feedback, Modifier.weight(1f))
            if (score.finished) Button(onClick = viewModel::newMatch) { Text("New match") }
            IconButton(onClick = onClose) { Icon(Icons.Default.FullscreenExit, contentDescription = "Close full screen") }
        }
    }
}

/** The game and who serves, or what voice scoring just heard. Large text leaves room for the game alone. */
@Composable
private fun Status(score: MatchScore, names: PlayerNames, feedback: VoiceFeedback?, modifier: Modifier) {
    // What was heard is about this score: once a tap changes it, the line goes back to the game.
    val scoreWhenHeard = remember(feedback) { score }
    val heard = feedback?.takeIf { score == scoreWhenHeard }
    val roomForTwo = LocalDensity.current.fontScale <= LARGE_TEXT
    Text(
        heard?.message ?: statusLine(score, names).let { if (roomForTwo) it else it.substringBefore('\n') },
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (heard?.isError == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
        style = MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun ScoreHalf(side: Side, label: String, score: MatchScore, modifier: Modifier, onAdd: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val serving = !score.finished && score.server == side
    Card(
        onClick = onAdd,
        enabled = !score.finished,
        modifier = modifier.fillMaxSize().semantics(mergeDescendants = true) { contentDescription = scoreDescription(side, label, score) },
        colors = CardDefaults.cardColors(
            containerColor = if (serving) colors.primary else colors.surfaceVariant,
            contentColor = if (serving) colors.onPrimary else colors.onSurface,
            disabledContainerColor = colors.surfaceVariant,
            disabledContentColor = colors.onSurface
        ),
        border = if (score.winner == side) BorderStroke(4.dp, colors.primary) else null
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp).clearAndSetSemantics { },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Line(label, MaterialTheme.typography.titleLarge)
            BigFigure("${if (score.finished) score.sets(side) else score.points(side)}", Modifier.weight(1f).fillMaxWidth())
            val games = if (score.finished) "Games won" else "Games: ${score.sets(side)}"
            Line(if (serving) "$games • Serving" else games, MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Line(text: String, style: TextStyle) =
    Text(text, style = style, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** One or two figures, as tall and wide as there is room for, whatever the text size setting. */
@Composable
private fun BigFigure(text: String, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Figures are about 0.7 of the font's size tall and 0.6 wide, and always get room for two.
        val size: Dp = min(maxHeight * 1.15f, maxWidth / 1.25f)
        val fontSize = with(LocalDensity.current) { size.toSp() }
        Box(Modifier.wrapContentSize(unbounded = true)) {
            Text(
                text,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = fontSize, lineHeight = fontSize, letterSpacing = 0.sp),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
