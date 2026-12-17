package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

const val RULES_DESTINATION = "Badminton Rules"

data class RuleSection(val title: String, val points: List<String>) {
    /** Read Aloud text: the heading, then each point as its own sentence. */
    fun spokenText(): String = (listOf("$title.") + points).joinToString("\n")
}

/** Quick reference for the BWF Laws players most often check. Summaries, not the full Laws text. */
val badmintonRuleSections = listOf(
    RuleSection(
        "Court lines: in or out?",
        listOf(
            "Line touch rule: if any part of the shuttle touches a boundary line when it lands, it is IN.",
            "Singles serve: inner (singles) side line and the back boundary line. Long and narrow.",
            "Doubles serve: outer (doubles) side line and the doubles long service line, 0.76 m inside the back line. Short and wide.",
            "Every serve must land beyond the short service line.",
            "Singles rally: inner side lines and back boundary line.",
            "Doubles rally: outer side lines and back boundary line (the full court)."
        )
    ),
    RuleSection(
        "Serving",
        listOf(
            "The whole shuttle must be below 1.15 m from the court surface when it is hit.",
            "Hit the base (cork) of the shuttle first.",
            "Once the serve starts, the racket must keep moving forward continuously. Pausing or faking mid-serve is a fault.",
            "Server and receiver stand in diagonally opposite service courts without touching the lines.",
            "Part of both feet must stay on the floor, stationary, until the shuttle is hit. Lifting, stepping or sliding a foot is a fault.",
            "Serve from the right court when the server's score is even, and from the left when it is odd."
        )
    ),
    RuleSection(
        "Shuttle and the net",
        listOf(
            "A shuttle that clips the net tape and lands in is GOOD, including on a serve.",
            "During a serve, a shuttle caught and held on top of the net, or caught in the net after passing over, is a LET (replay the rally).",
            "During a rally, a shuttle caught in or on the net is a FAULT against the hitter.",
            "A shuttle that fails to pass over the net is a fault."
        )
    ),
    RuleSection(
        "Touching the net and posts",
        listOf(
            "Touching the net or its supports with your racket, body or clothing while the shuttle is in play is a FAULT.",
            "Contact after the rally has ended (shuttle on the floor) is not a fault."
        )
    ),
    RuleSection(
        "Common faults",
        listOf(
            "Double hit: the same player hits the shuttle twice in succession, or partners hit it one after another.",
            "Sling or carry: the shuttle is caught and held on the racket, then slung.",
            "Invasion over the net: hitting the shuttle on the opponent's side. Following through over the net after contact on your own side is allowed.",
            "Invasion under the net: entering the opponent's court with racket or body so they are obstructed or distracted.",
            "Obstruction: blocking an opponent's legal stroke where the shuttle is followed over the net.",
            "Distraction: deliberately distracting an opponent, e.g. by shouting or gesturing.",
            "The shuttle touches your body or clothing, or hits the ceiling or walls."
        )
    ),
    RuleSection(
        "Scoring: BWF 3×15 (standard from January 2027)",
        listOf(
            "The BWF has approved 3×15 as the standard scoring system, with a proposed start of 4 January 2027.",
            "Best of 3 games to 15 points. Every rally wins a point.",
            "At 14–14 you need a 2-point lead. At 20–20 the next point wins (cap at 21).",
            "60-second interval when the leading score reaches 8. In the deciding game, change ends when a side first reaches 8."
        )
    ),
    RuleSection(
        "Scoring: BWF 3×21 (classic, still allowed)",
        listOf(
            "3×21 remains an approved alternative, and clubs and leagues may keep using it.",
            "Best of 3 games to 21 points. Every rally wins a point.",
            "At 20–20 you need a 2-point lead. At 29–29 the next point wins (cap at 30).",
            "60-second interval when the leading score reaches 11. In the deciding game, change ends when a side first reaches 11."
        )
    ),
    RuleSection(
        "Scoring: both systems",
        listOf(
            "The winner of a rally serves the next one.",
            "Up to 2 minutes between games, and the players change ends after each game.",
            "The winner of a game serves first in the next game.",
            "In a one-game match, that game is the deciding game, so the players also change ends at the interval point."
        )
    )
)

@Composable
fun RulesScreen(onBack: () -> Unit) {
    val readAloud = rememberReadAloudController()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppBackButton(onClick = onBack)
                Text(RULES_DESTINATION, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Text(
                "Quick answers to the BWF Laws players check most. For tournaments, the official BWF Laws of Badminton apply.",
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ReadAloudButton(
                controller = readAloud,
                key = "rules:all",
                subject = "all the rules",
                modifier = Modifier.padding(top = 8.dp)
            ) { badmintonRuleSections.joinToString("\n") { it.spokenText() } }
        }
        items(badmintonRuleSections, key = { it.title }) { section ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        section.title,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    section.points.forEach { point ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(point, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    ReadAloudButton(
                        controller = readAloud,
                        key = "rules:${section.title}",
                        subject = "the ${section.title.lowercase()} rules"
                    ) { section.spokenText() }
                }
            }
        }
    }
}
