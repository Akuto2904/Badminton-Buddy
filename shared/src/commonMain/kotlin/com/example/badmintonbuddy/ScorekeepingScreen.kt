package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.delay

/** The app's one scoreboard, shared by the Match tab, Today and Match history; starts on the last-used format. */
@Composable
fun scorekeepingViewModel(): ScorekeepingViewModel = viewModel(key = "scorekeeping") {
    ScorekeepingViewModel(
        initialConfig = SettingsRepository.scoreConfig.value,
        onConfigChange = SettingsRepository::setScoreConfig,
        promptsEnabled = { SettingsRepository.matchPromptsEnabled.value },
        onPlayed = { id, sitting ->
            HealthExport.sync?.let { sync ->
                DatabaseProvider.repository?.matches?.load(id)?.let { sync.recordMatch(it.createdAtMillis, sitting) }
            }
        }
    )
}

/** The Match tab: the live scoreboard, its setup, and voice scoring. Match history and the rules open from the top. */
@Composable
fun ScorekeepingScreen(
    /** Turning the phone on its side fills the screen with the score. */
    phoneSideways: Boolean,
    /** Told when the score fills the screen, so the tabs can make way. */
    onFullScreenChange: (Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenRules: () -> Unit,
    viewModel: ScorekeepingViewModel = scorekeepingViewModel()
) {
    val score = viewModel.score
    val micPermission = rememberMicPermission()
    val voice = rememberVoiceScoringController(viewModel, micPermission)
    val promptsOn by SettingsRepository.matchPromptsEnabled.collectAsState()
    val prompt = viewModel.prompt?.takeIf { promptsOn }
    val haptics = LocalHapticFeedback.current
    // Each new prompt buzzes once and is announced once (unless a voice command already announced it).
    LaunchedEffect(prompt?.id) {
        val raised = prompt ?: return@LaunchedEffect
        if (viewModel.claimPromptHaptic(raised)) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        voice.announce(raised)
    }
    // Nobody taps the phone during a long rally, so it would go dark mid-match. Released when the match
    // ends or the screen leaves composition.
    if (voice.enabled || score.underWay) KeepScreenOn()
    val banner = prompt?.takeIf { raised -> raised.events.none { it is MatchEvent.MatchOver } }

    val fullScoreboard = rememberFullScoreboardState(phoneSideways)
    if (fullScoreboard.isOpen) {
        FullScreenWindow(sideways = fullScoreboard.turnScreen)
        DisposableEffect(Unit) {
            onFullScreenChange(true)
            onDispose { onFullScreenChange(false) }
        }
        // Takes Back before the app's own handler, so it leaves full screen first.
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = true,
            onBackCompleted = fullScoreboard.close
        )
        FullScoreboard(viewModel, voice, banner, onClose = fullScoreboard.close)
    } else {
        Scoreboard(viewModel, voice, micPermission, banner, promptsOn, onOpenHistory, onOpenRules, onFullScreen = fullScoreboard.open)
    }
}

/** The scoreboard with its setup, court and voice scoring, one under the other. */
@Composable
private fun Scoreboard(
    viewModel: ScorekeepingViewModel,
    voice: VoiceScoringController,
    micPermission: MicPermission,
    banner: MatchPrompt?,
    promptsOn: Boolean,
    onOpenHistory: () -> Unit,
    onOpenRules: () -> Unit,
    onFullScreen: () -> Unit
) {
    val score = viewModel.score
    val config = score.config
    val names = viewModel.names
    val type = config.matchType
    var editingNames by rememberSaveable { mutableStateOf(false) }
    val formatTipPending by SettingsRepository.scoringFormatTipPending.collectAsState()
    val list = rememberLazyListState()
    ScrollToTopOnReselect(list)

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TabTitle("Match", Modifier.weight(1f))
                IconButton(onClick = onFullScreen, modifier = Modifier.offset(x = 12.dp)) {
                    Icon(Icons.Default.Fullscreen, contentDescription = "Full-screen scoreboard")
                }
            }
        }

        item {
            TileGrid(
                listOf(
                    TileItem("Match history", Icons.Default.History, onOpenHistory),
                    TileItem("Rules", Icons.AutoMirrored.Filled.MenuBook, onOpenRules)
                )
            )
        }

        // The defaults let scoring start at once, so setup stays closed until it is wanted.
        item(key = "setup") { MatchSetupCard(viewModel, promptsOn, onEditNames = { editingNames = true }) }

        if (formatTipPending && config.format != ScoringFormat.BWF_15) {
            item {
                ScoringFormatTip(
                    onSwitch = {
                        viewModel.setFormat(ScoringFormat.BWF_15)
                        SettingsRepository.dismissScoringFormatTip()
                    },
                    onDismiss = SettingsRepository::dismissScoringFormatTip
                )
            }
        }

        item {
            Text(
                statusLine(score, names),
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (score.finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Side.entries.forEach { side ->
                    ScorePanel(
                        side = side,
                        label = names.team(side, type),
                        score = score,
                        onAdd = { viewModel.addPoint(side) },
                        onRemove = { viewModel.removePoint(side) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (banner != null) {
            item(key = "prompt-${banner.id}") {
                MatchPromptBanner(banner, onDismiss = viewModel::dismissPrompt)
            }
        }

        item { ScoreActions(viewModel) }

        if (!score.finished) {
            item(key = "court") {
                ExpandableCard("Court positions", "Who stands where, and who serves", Icons.Default.GridView, startOpen = true) {
                    CourtPositionsDiagram(score = score, names = names)
                    if (type == MatchType.DOUBLES) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Side.entries.forEach { side ->
                                TextButton(onClick = { viewModel.swapPositions(side) }) {
                                    Text("Swap ${names.short(side, type)} sides")
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "voice") { VoiceScoringSection(scoreboard = viewModel, controller = voice, permission = micPermission) }

        if (score.finishedSets.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Completed games", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        score.finishedSets.forEachIndexed { index, set ->
                            Text(
                                "Game ${index + 1}: ${names.short(Side.A, type)} ${set.pointsA} – ${set.pointsB} " +
                                    "${names.short(Side.B, type)}  (${names.short(set.winner, type)} won)",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        item {
            MutedText(
                if (viewModel.currentRecordId != null) "This match is saved in Match history after each game."
                else "Matches are saved in Match history after their first game."
            )
        }
    }

    if (editingNames) {
        NamesDialog(
            names = names,
            type = type,
            onNameChange = viewModel::setName,
            onDismiss = { editingNames = false }
        )
    }
}

/** Everything about the match except the score. Closed, its second line says how the match is set up. */
@Composable
private fun MatchSetupCard(viewModel: ScorekeepingViewModel, promptsOn: Boolean, onEditNames: () -> Unit) {
    val config = viewModel.score.config
    var customOpen by rememberSaveable { mutableStateOf(false) }
    ExpandableCard("Match settings", matchSetupSummary(config, viewModel.names), Icons.Default.Tune) {
        ChoiceRow(MatchType.entries.map { it to it.label }, config.matchType, viewModel::setMatchType)
        OutlinedButton(onClick = onEditNames, modifier = Modifier.fillMaxWidth()) { Text("Edit player names") }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Scoring", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        val showCustom = config.format == ScoringFormat.CUSTOM || customOpen
        val shownFormat = if (showCustom) ScoringFormat.CUSTOM else config.format
        ChoiceChips(ScoringFormat.entries.map { it to it.label }, shownFormat) { option ->
            customOpen = option == ScoringFormat.CUSTOM
            viewModel.setFormat(option)
        }
        MutedText(
            formatDescription(config, shownFormat) + " Changing the scoring starts a new match.",
            style = MaterialTheme.typography.bodySmall
        )
        if (showCustom) CustomFormat(viewModel, config)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LabelledSwitch(
            "Interval and end-change prompts",
            "Interval at ${config.intervalPoint}, change ends between games and at ${config.intervalPoint} " +
                "in the deciding game, 2-minute break between games",
            promptsOn,
            SettingsRepository::setMatchPromptsEnabled
        )
    }
}

/** "Singles • BWF 3×15 • Dillon v Sam". */
internal fun matchSetupSummary(config: ScoreConfig, names: PlayerNames): String {
    val type = config.matchType
    val scoring = if (config.format == ScoringFormat.CUSTOM) "Best of ${config.bestOf} to ${config.targetPoints}" else "BWF ${config.format.shortLabel}"
    return "${type.label} • $scoring • ${names.short(Side.A, type)} v ${names.short(Side.B, type)}"
}

@Composable
private fun CustomFormat(viewModel: ScorekeepingViewModel, config: ScoreConfig) {
    ChoiceRow(listOf(1 to "Best of 1", 3 to "Best of 3"), config.bestOf, viewModel::setBestOf)
    ChoiceChips(ScoreConfig.PRESET_TARGETS.map { it to "$it points" }, config.targetPoints, viewModel::setTargetPoints)
    CustomTargetStepper(target = config.targetPoints, onTargetChange = viewModel::setTargetPoints)
    LabelledSwitch(
        "Win by 2 points",
        if (config.winByTwo) "Games end at ${config.pointCap} at the latest" else "First to ${config.targetPoints} wins the game",
        config.winByTwo,
        viewModel::setWinByTwo
    )
}

/**
 * Undo sits right under the score, where a slip is noticed. Starting over is behind "More" during a
 * match, because it is easy to hit by accident; Undo takes that back too, and a line says so.
 */
@Composable
private fun ScoreActions(viewModel: ScorekeepingViewModel) {
    val score = viewModel.score
    var startedOver by rememberSaveable { mutableStateOf<String?>(null) }
    val untouched = Side.entries.all { score.points(it) == 0 }
    LaunchedEffect(untouched) { if (!untouched) startedOver = null }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (score.finished) {
                Button(onClick = viewModel::newMatch) { Text("New match") }
                OutlinedButton(onClick = viewModel::continueMatch) { Text("Add a game") }
                ShareMatchButton(score.config, score.finishedSets, score.winner, viewModel.names, viewModel.lastPlayedMillis)
            }
            OutlinedButton(
                onClick = {
                    startedOver = null
                    viewModel.undo()
                },
                enabled = viewModel.canUndo
            ) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text("Undo", Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
            if (!score.finished) {
                OutlinedButton(onClick = viewModel::switchServer) { Text("Switch server") }
                StartOverMenu(
                    onResetGame = {
                        viewModel.resetSet()
                        startedOver = "Game reset."
                    },
                    onNewMatch = {
                        viewModel.newMatch()
                        startedOver = "New match."
                    }
                )
            }
        }
        startedOver?.let {
            MutedText("$it Undo brings the old score back.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@Composable
private fun StartOverMenu(onResetGame: () -> Unit, onNewMatch: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text("More")
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        AppMenu(expanded = open, onDismiss = { open = false }) {
            listOf("Reset this game" to onResetGame, "New match" to onNewMatch).forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        open = false
                        action()
                    }
                )
            }
        }
    }
}

/** What the chosen format means, under the format chips. */
private fun formatDescription(config: ScoreConfig, shownAs: ScoringFormat): String = when (shownAs) {
    ScoringFormat.BWF_15 -> "Best of 3 games to 15. At 14-all, win by 2, up to 21 (at 20-all the next point wins). " +
        "The BWF standard from January 2027."
    ScoringFormat.BWF_21 -> "Best of 3 games to 21. At 20-all, win by 2, up to 30 (at 29-all the next point wins). " +
        "Still approved for clubs and leagues."
    ScoringFormat.CUSTOM -> "Best of ${config.bestOf}, games to ${config.targetPoints}" +
        (if (config.winByTwo) ", win by 2 up to ${config.pointCap}." else ", first to ${config.targetPoints} wins.")
}

@Composable
private fun ScoringFormatTip(onSwitch: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("New: BWF 3×15 scoring", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "The BWF has approved best of 3 games to 15 points as the standard, from January 2027. " +
                    "You're still on 3×21, which clubs and leagues may keep using. You can change this any time in Match settings.",
                style = MaterialTheme.typography.bodyMedium
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSwitch) { Text("Switch to 3×15") }
                TextButton(onClick = onDismiss) { Text("Keep 3×21") }
            }
        }
    }
}

/** Interval or between-games banner with its countdown; dismissible. */
@Composable
internal fun MatchPromptBanner(prompt: MatchPrompt, onDismiss: () -> Unit) {
    val secondsLeft by produceState(prompt.secondsLeft(currentTimeMillis()), prompt.id) {
        while (value > 0) {
            delay(250)
            value = prompt.secondsLeft(currentTimeMillis())
        }
    }
    val changeEnds = prompt.events.any { it is MatchEvent.ChangeEnds }
    val interval = prompt.events.any { it is MatchEvent.MidGameInterval }
    val title = when {
        interval && changeEnds -> "Interval: change ends"
        interval -> "Interval"
        else -> "Game over: change ends"
    }
    val timer = if (secondsLeft > 0) formatDuration(secondsLeft) else "Time's up"
    Card(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        interval && changeEnds -> "Deciding game: swap ends now. Up to 60 seconds."
                        interval -> "Up to 60 seconds."
                        else -> "Swap ends. Up to 2 minutes before the next game."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(timer, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

internal fun statusLine(score: MatchScore, names: PlayerNames): String {
    val type = score.config.matchType
    if (score.finished) {
        val winner = score.winner
            ?: return "Series level at ${score.setsA}–${score.setsB} games"
        return "${names.team(winner, type)} wins the match ${score.sets(winner)}–${score.sets(winner.other)}!"
    }
    val extraGame = score.setLimit?.let { " • Extra game ${score.currentSetNumber} of $it" }.orEmpty()
    val service = score.service
    val server = names.player(service.servingSide, service.serverIndex, type)
    val receiver = names.player(service.receivingSide, service.receiverIndex, type)
    return "Game ${score.currentSetNumber} • Games ${score.setsA}–${score.setsB}$extraGame\n" +
        "$server serves from the ${service.box.label.lowercase()} to $receiver"
}

/** One side's score for TalkBack, on both scoreboards. */
internal fun scoreDescription(side: Side, label: String, score: MatchScore): String {
    val games = counted(score.sets(side), "game")
    if (score.finished) return "$label: $games won"
    return "$label: ${counted(score.points(side), "point")}, $games" + (if (score.server == side) ", serving" else "") + ". Tap to add a point."
}

@Composable
private fun ScorePanel(
    side: Side,
    label: String,
    score: MatchScore,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val serving = !score.finished && score.server == side
    val points = score.points(side)
    val finished = score.finished
    Card(
        onClick = onAdd,
        enabled = !finished,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = scoreDescription(side, label, score) },
        colors = CardDefaults.cardColors(
            containerColor = if (serving) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        border = if (score.winner == side) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // The card's own description says all of this, so TalkBack would otherwise read it twice.
            Column(
                Modifier.clearAndSetSemantics { },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(
                    if (serving) "● SERVING" else " ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                // No game is in play once the match is over, so the big figure becomes the result.
                Text(
                    "${if (finished) score.sets(side) else points}",
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(if (finished) "Games won" else "Games: ${score.sets(side)}", style = MaterialTheme.typography.titleMedium)
            }
            if (!finished) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedIconButton(onClick = onRemove, enabled = points > 0) {
                        Icon(Icons.Default.Remove, contentDescription = "Remove point from $label")
                    }
                    Button(onClick = onAdd, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Default.Add, contentDescription = "Add point to $label")
                    }
                }
            }
        }
    }
}

/**
 * Mini court, Team B at the top (facing down) and Team A at the bottom (facing up) at the start of
 * the match; after each change of ends ([MatchScore.endsSwapped]) the two halves swap so the diagram
 * still matches where the players stand. Each team's right court is on its own right, so the near
 * team's right is bottom-right and the far team's right is top-left: diagonal.
 */
@Composable
private fun CourtPositionsDiagram(score: MatchScore, names: PlayerNames) {
    val type = score.config.matchType
    val service = score.service

    @Composable
    fun box(side: Side, box: CourtBox, modifier: Modifier) {
        val isServer = side == service.servingSide && box == service.box
        val isReceiver = side == service.receivingSide && box == service.box
        val playerIndex = if (type == MatchType.SINGLES) 0 else score.playerIn(side, box)
        // Singles: only the two active courts are occupied.
        val occupant = if (type == MatchType.DOUBLES || isServer || isReceiver) names.player(side, playerIndex, type) else null
        val colors = MaterialTheme.colorScheme
        val container = when {
            isServer -> colors.primary
            isReceiver -> colors.primaryContainer
            else -> colors.surfaceVariant
        }
        val content = when {
            isServer -> colors.onPrimary
            isReceiver -> colors.onPrimaryContainer
            else -> colors.onSurfaceVariant
        }
        val role = when {
            isServer -> "SERVER"
            isReceiver -> "RECEIVER"
            else -> null
        }
        Box(
            modifier = modifier
                .heightIn(min = 64.dp)
                .background(container)
                .border(1.dp, colors.outline)
                .padding(6.dp)
                .clearAndSetSemantics {
                    contentDescription = "${names.short(side, type)} ${box.label.lowercase()} service court: " +
                        (occupant ?: "empty") + (role?.let { ", ${it.lowercase()}" } ?: "")
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${box.label} court",
                    style = MaterialTheme.typography.labelSmall,
                    color = content
                )
                if (occupant != null) {
                    Text(
                        occupant,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = content,
                        textAlign = TextAlign.Center
                    )
                }
                if (role != null) {
                    Text(role, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = content)
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val far = if (score.endsSwapped) Side.A else Side.B
        val near = far.other
        Text(names.team(far, type), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))) {
            // The far side faces down the screen: its right court is on the screen's left.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                box(far, CourtBox.RIGHT, Modifier.weight(1f).fillMaxHeight())
                box(far, CourtBox.LEFT, Modifier.weight(1f).fillMaxHeight())
            }
            Box(
                Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.onSurface)
                    .semantics { contentDescription = "Net" }
            )
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                box(near, CourtBox.LEFT, Modifier.weight(1f).fillMaxHeight())
                box(near, CourtBox.RIGHT, Modifier.weight(1f).fillMaxHeight())
            }
        }
        Text(names.team(near, type), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        MutedText(
            if (type == MatchType.SINGLES) "Even score: serve from the right. Odd: from the left."
            else "Serving side wins: server switches courts. Receiving side wins: no one moves and they serve.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun NamesDialog(
    names: PlayerNames,
    type: MatchType,
    onNameChange: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    // Singles uses one name per side (indexes 0 and 2); doubles uses all four.
    val fields = if (type == MatchType.SINGLES) listOf(0 to Side.A, 2 to Side.B)
    else listOf(0 to Side.A, 1 to Side.A, 2 to Side.B, 3 to Side.B)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Player names") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MutedText(
                    "Optional. Leave blank to use the default.",
                    style = MaterialTheme.typography.bodySmall
                )
                fields.forEach { (index, side) ->
                    val placeholder = PlayerNames().player(side, index % 2, type)
                    OutlinedTextField(
                        value = names.entries[index],
                        onValueChange = { onNameChange(index, it) },
                        label = { Text(if (type == MatchType.SINGLES) "Side ${side.name}" else "Team ${side.name} player") },
                        placeholder = { Text(placeholder) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

/** Custom points per game: a numeric field plus −/+ steppers, always clamped to 1–99. */
@Composable
private fun CustomTargetStepper(target: Int, onTargetChange: (Int) -> Unit) {
    var text by remember(target) { mutableStateOf(target.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Custom", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        OutlinedIconButton(
            onClick = { onTargetChange(ScoreConfig.clampTarget(target - 1)) },
            enabled = target > ScoreConfig.MIN_TARGET
        ) { Icon(Icons.Default.Remove, contentDescription = "Fewer points per game") }
        OutlinedTextField(
            value = text,
            onValueChange = { input ->
                val digits = input.filter(Char::isDigit).take(2)
                text = digits
                if (digits.isNotEmpty()) onTargetChange(ScoreConfig.parseTarget(digits, target))
            },
            modifier = Modifier.width(88.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("1–99") },
            label = { Text("Points") }
        )
        OutlinedIconButton(
            onClick = { onTargetChange(ScoreConfig.clampTarget(target + 1)) },
            enabled = target < ScoreConfig.MAX_TARGET
        ) { Icon(Icons.Default.Add, contentDescription = "More points per game") }
    }
}
