package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// A drill's figures, as its summary and its page in Training History both show them.

internal const val REACTIONS_TITLE = "Reactions (est.)"

/** Speed for each direction, and reaction time if it was measured. Directions without a move show zeros. */
@Composable
internal fun DirectionCard(figures: List<DirectionSpeed>, reactions: ReactionSummary?, note: String? = null) {
    val naming = cornerNaming()
    val fastest = figures.maxOfOrNull { it.topMs } ?: 0f
    // Columns would be too narrow for large text, which gets each direction's figures under its name.
    val inColumns = LocalDensity.current.fontScale <= LARGE_TEXT
    TitledCard("By direction (est.)", spacing = 8.dp) {
        if (inColumns) {
            FiguresLine(
                cells = listOfNotNull("Direction", "Moves", "Avg\nm/s", "Top\nm/s", if (reactions != null) "React\nms" else null),
                description = null,
                header = true
            )
        }
        figures.forEachIndexed { index, row ->
            if (inColumns || index > 0) HorizontalDivider()
            val name = naming.name(row.direction)
            val reaction = reactions?.medianFor(row.direction)
            val inWords = listOfNotNull(
                counted(row.moves, "move"),
                "average ${formatSpeed(row.averageMs)}",
                "top ${formatSpeed(row.topMs)}",
                if (reactions != null) "reaction ${reaction?.let(::formatReaction) ?: "not measured"}" else null
            )
            if (inColumns) {
                FiguresLine(
                    cells = listOfNotNull(
                        wrappable(name),
                        "${row.moves}",
                        ProgressStats.oneDecimal(row.averageMs),
                        ProgressStats.oneDecimal(row.topMs),
                        if (reactions != null) reaction?.toString() ?: "–" else null
                    ),
                    description = "$name: ${inWords.joinToString()}",
                    boldTop = row.moves > 0 && row.topMs == fastest
                )
            } else {
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { inWords.forEach { MutedText(it) } }
                }
            }
        }
        note?.let { CardNote(it) }
    }
}

/** One line of the table: the direction, then its numbers in columns. TalkBack reads [description] instead. */
@Composable
private fun FiguresLine(cells: List<String>, description: String?, header: Boolean = false, boldTop: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { description?.let { contentDescription = it } },
        verticalAlignment = if (header) Alignment.Bottom else Alignment.CenterVertically
    ) {
        cells.forEachIndexed { index, cell ->
            Text(
                cell,
                Modifier.weight(if (index == 0) 1.8f else 1f),
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (index == 0 || (boldTop && index == TOP_SPEED_COLUMN)) FontWeight.SemiBold else null,
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End
            )
        }
    }
}

private const val TOP_SPEED_COLUMN = 3

internal fun reactionFacts(r: ReactionSummary): List<Pair<String, String>> = listOfNotNull(
    "Reaction time (median)" to (r.medianMs?.let(::formatReaction) ?: "No reaction measured"),
    r.bestMs?.let { "Best reaction" to formatReaction(it) },
    "Measured reactions" to "${r.valid}",
    "Started too early" to "${r.anticipated}",
    "Missed" to "${r.missed}",
    if (r.fakesShown > 0) "Fooled by fake cues" to "${r.fakesFooled} of ${r.fakesShown}" else null
)
