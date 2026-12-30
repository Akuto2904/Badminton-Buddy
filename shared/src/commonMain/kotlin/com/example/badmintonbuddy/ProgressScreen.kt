package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

const val PROGRESS_DESTINATION = "Progress"

/**
 * "Your progress": trends from data the app already stores (no new permissions or tracking).
 * Data is loaded through date-range queries and aggregated off the main thread; it refreshes by
 * itself when a drill or match is saved.
 */
@Composable
fun ProgressScreen(
    onBack: () -> Unit,
    /** Starts a focus drill on the corner at the given pace (seconds per move). */
    onTrainCorner: (CourtDirection, Float) -> Unit
) {
    val repository = DatabaseProvider.repository
    val range by SettingsRepository.progressRange.collectAsState()
    val playerName by SettingsRepository.playerName.collectAsState()
    val tz = UtcOffsetAt.device
    val fromMillis = remember(range) { ProgressStats.loadFromMillis(range, currentTimeMillis(), tz) }
    val data by remember(repository, fromMillis) {
        repository?.observeProgressData(fromMillis) ?: flowOf(ProgressData(emptyList(), emptyList(), emptyList(), null))
    }.collectAsState(initial = null)
    val report by produceState<ProgressReport?>(null, data, range, playerName) {
        val loaded = data
        value = if (loaded == null) null else withContext(Dispatchers.Default) {
            ProgressStats.report(loaded.sessions, loaded.matches, range, currentTimeMillis(), tz, playerName, loaded.activityMillis)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppBackButton(onClick = onBack)
                Text(
                    "Your progress",
                    modifier = Modifier.padding(start = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressRange.entries.forEach { option ->
                    FilterChip(
                        selected = option == range,
                        onClick = { SettingsRepository.setProgressRange(option) },
                        label = { Text(option.label) }
                    )
                }
            }
        }
        val current = report
        if (current == null || current.range != range) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                    Text("Loading your progress…", Modifier.padding(start = 12.dp))
                }
            }
            return@LazyColumn
        }
        item { HeadlineCard(current.headline) }
        item { ConsistencyTiles(current.consistency, current.range) }
        item { SpeedSection(current) }
        item { RateSection(current) }
        item { ReactionSection(current) }
        item {
            CornerSection(current) { corner ->
                onTrainCorner(corner, data?.latestPaceSeconds ?: QUICK_START_DRILL.intervalSeconds)
            }
        }
        item { MatchSection(current.matches, current.range, playerName) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HeadlineCard(headline: Headline?) {
    if (headline == null) {
        EmptyState(
            "Your headline appears once you have ${ProgressStats.MIN_HEADLINE_SESSIONS} drills with the motion sensor on " +
                "in the last 4 weeks and in the 4 weeks before."
        )
        return
    }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(headline.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Based on ${headline.recentSessions} recent and ${headline.previousSessions} earlier drills with the motion sensor on.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ConsistencyTiles(c: Consistency, range: ProgressRange) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Consistency")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("This week", "${c.drillsThisWeek} drills", "${c.matchesThisWeek} matches", Modifier.weight(1f))
            Tile("Current streak", days(c.currentStreakDays), "drill or match each day", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Longest streak", days(c.longestStreakDays), "all time", Modifier.weight(1f))
            Tile(
                "Totals, ${range.phrase}",
                "${c.totalSessions} drills",
                "${c.totalReps} reps · ${c.activeMinutes} active min",
                Modifier.weight(1f)
            )
        }
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

@Composable
private fun Tile(title: String, value: String, detail: String, modifier: Modifier) {
    OutlinedCard(modifier.heightIn(min = 96.dp).semantics(mergeDescendants = true) { }) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SpeedSection(report: ProgressReport) {
    SectionCard("Average speed") {
        val points = report.speed.count { it.averageMs != null }
        if (points < ProgressStats.MIN_CHART_POINTS) {
            EmptyState(ProgressText.emptyTrend(points, "speed trend"))
            return@SectionCard
        }
        TrendLineChart(
            xLabels = report.speed.map { it.label },
            series = listOf(
                ChartSeries("Average", report.speed.map { it.averageMs }),
                ChartSeries("Top speed", report.speed.map { it.topMs }, dashed = true, marker = ChartMarker.SQUARE)
            ),
            unit = "m/s",
            summary = ProgressText.speedSummary(report.range, report.speed)
        )
        ChartTable(
            header = listOf("Week of", "Average", "Top", "Drills"),
            rows = report.speed.map {
                listOf(it.label, it.averageMs?.let(::speedText) ?: "–", it.topMs?.let(::speedText) ?: "–", "${it.sessions}")
            },
            toggleKey = "speed-table"
        )
    }
}

private fun speedText(value: Float) = "${ProgressStats.oneDecimal(value)} m/s"

@Composable
private fun RateSection(report: ProgressReport) {
    SectionCard("Moves per minute") {
        val points = report.rate.count { it.movesPerMinute != null }
        if (points < ProgressStats.MIN_CHART_POINTS) {
            EmptyState(ProgressText.emptyTrend(points, "moves-per-minute trend"))
            return@SectionCard
        }
        TrendLineChart(
            xLabels = report.rate.map { it.label },
            series = listOf(ChartSeries("Moves per minute", report.rate.map { it.movesPerMinute })),
            unit = "moves/min",
            summary = ProgressText.rateSummary(report.range, report.rate)
        )
        ChartTable(
            header = listOf("Week of", "Moves/min", "Drills"),
            rows = report.rate.map { listOf(it.label, it.movesPerMinute?.let(ProgressStats::oneDecimal) ?: "–", "${it.sessions}") },
            toggleKey = "rate-table"
        )
    }
}

@Composable
private fun ReactionSection(report: ProgressReport) {
    SectionCard("Reaction time (est.)") {
        val points = report.reaction.count { it.medianMs != null }
        if (points < ProgressStats.MIN_CHART_POINTS) {
            EmptyState(ProgressText.emptyTrend(points, "reaction-time trend"))
        } else {
            TrendLineChart(
                xLabels = report.reaction.map { it.label },
                series = listOf(ChartSeries("Reaction time", report.reaction.map { it.medianMs })),
                unit = "ms",
                summary = ProgressText.reactionSummary(report.range, report.reaction)
            )
            ChartTable(
                header = listOf("Week of", "Reaction", "Drills"),
                rows = report.reaction.map {
                    listOf(it.label, it.medianMs?.let { ms -> formatReaction(ms.roundToInt()) } ?: "–", "${it.sessions}")
                },
                toggleKey = "reaction-table"
            )
        }
        Text(
            "Estimated by your phone's motion sensor; lower is quicker. $PHONE_PLACEMENT_TIP " +
                "Drills with Bluetooth sound or in group mode aren't included.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CornerSection(report: ProgressReport, onTrain: (CourtDirection) -> Unit) {
    val comparison = report.corners
    val byReaction = comparison.basis == CornerBasis.REACTION
    SectionCard(if (byReaction) "Corner reactions" else "Corner speeds") {
        if (!byReaction && comparison.corners.all { it.averageMs == null }) {
            EmptyState("Do drills with the motion sensor on to compare your speed to each corner.")
            return@SectionCard
        }
        val weakest = comparison.weakest
        val naming = cornerNaming()
        CornerBarChart(comparison.corners, weakest, ProgressText.cornerSummary(report.range, comparison, naming), basis = comparison.basis)
        ChartTable(
            header = listOf("Corner", "Speed", "Moves", "Reaction", "Reactions"),
            rows = comparison.corners.map {
                listOf(
                    naming.name(it.direction), it.averageMs?.let(::speedText) ?: "–", "${it.moves}",
                    it.reaction?.let { r -> formatReaction(r.medianMs) } ?: "–", "${it.reaction?.reactions ?: 0}"
                )
            },
            toggleKey = "corner-table"
        )
        Text(ProgressText.cornerHint(comparison, naming), style = MaterialTheme.typography.bodyMedium)
        if (weakest != null) {
            Button(onClick = { onTrain(weakest) }, modifier = Modifier.fillMaxWidth()) {
                Text("Train this corner (${naming.name(weakest)})")
            }
            Text(
                "Starts a drill to all six corners with about 40% of cues to ${naming.name(weakest)}, at your usual pace.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MatchSection(trends: MatchTrends, range: ProgressRange, playerName: String) {
    SectionCard("Match results") {
        val name = playerName.trim()
        if (trends.countedMatches == 0) {
            EmptyState(
                if (name.isEmpty()) {
                    "Add your name in Profile & settings, then enter it as a player on the scoreboard to see your win rate."
                } else {
                    "No finished matches with \"$name\" as a player in this range. Enter your profile name on the scoreboard to track your win rate."
                }
            )
            return@SectionCard
        }
        Text(
            "Win rate by month",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() }
        )
        Column(Modifier.semantics(mergeDescendants = true) { }) {
            trends.monthly.forEach {
                Text("${it.label}: ${ProgressText.percent(it.winRate)} (${it.wins} won, ${it.losses} lost)", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (trends.opponents.isNotEmpty()) {
            Text(
                "Against regular opponents",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() }
            )
            trends.opponents.forEach {
                Text("vs ${it.opponent}: ${it.wins} won, ${it.losses} lost", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            EmptyState("Opponent records appear after ${ProgressStats.MIN_OPPONENT_MATCHES} finished matches against the same opponent.")
        }
        val note = buildString {
            append("Counts finished matches where \"$name\" is one of the players, ${range.phrase}.")
            if (trends.unidentifiedMatches > 0) {
                append(" ${trends.unidentifiedMatches} other finished match")
                append(if (trends.unidentifiedMatches == 1) " isn't" else "es aren't")
                append(" included because your name isn't on exactly one side.")
            }
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Small Home card: the headline if there is one, otherwise the current streak. */
@Composable
fun ProgressHomeCard(headline: Headline?, currentStreakDays: Int, onOpen: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "YOUR PROGRESS",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                when {
                    headline != null -> headline.text
                    currentStreakDays > 0 -> "Current streak: ${days(currentStreakDays)}"
                    else -> "See your speed, consistency and match trends"
                },
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}
