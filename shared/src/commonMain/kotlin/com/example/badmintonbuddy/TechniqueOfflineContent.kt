package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Shown instead of the YouTube player (and above the list) while the device is offline. */
@Composable
fun OfflineVideoNotice(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("You're offline", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Tutorial videos stream from YouTube and need an internet connection. " +
                    "The written guide below works offline.",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

/** Expandable step-by-step guide bundled with the app. */
@Composable
fun TechniqueGuideCard(guide: TechniqueGuide, startExpanded: Boolean, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(guide.category, startExpanded) { mutableStateOf(startExpanded) }
    // The card only appears offline; it leaves composition when the connection returns, which stops reading.
    val readAloud = rememberReadAloudController()
    OutlinedCard(
        onClick = { expanded = !expanded },
        modifier = modifier.fillMaxWidth().semantics {
            stateDescription = if (expanded) "Expanded" else "Collapsed"
        }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "WRITTEN GUIDE • WORKS OFFLINE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "${guide.category}: step by step",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Hide steps" else "Show steps",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Text(guide.summary, style = MaterialTheme.typography.bodyMedium)
            ReadAloudButton(
                controller = readAloud,
                key = "technique:${guide.category}",
                subject = "the ${guide.category.lowercase()} guide"
            ) { guide.spokenText() }
            if (expanded) {
                guide.steps.forEachIndexed { index, step ->
                    Text("${index + 1}. $step", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "Common mistakes",
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                guide.mistakes.forEach { mistake ->
                    Text("• $mistake", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Text(
                    "Tap to show the steps",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
