package com.example.badmintonbuddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The Smart switch: call the corners the player reaches slowly more often (see [SmartWeights]). */
@Composable
internal fun SmartModeCard(isDrillActive: Boolean, config: DrillConfig, onToggle: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.switchRow(value = config.smart, enabled = !isDrillActive, onValueChange = onToggle),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Smart", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    MutedText(
                        "Targets your slow corners",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = config.smart, onCheckedChange = null, enabled = !isDrillActive)
            }
            if (config.smart) {
                MutedText(
                    if (config.selectedDirections.size < 3) {
                        "Choose at least 3 corners, or there is nothing to favour."
                    } else {
                        "Goes by your average speed to each corner: in this drill once each has been called " +
                            "${SmartWeights.MIN_CUES} times, and in your last ${SmartWeights.SESSIONS} drills until then. " +
                            "A call you don't move for counts as slow. $PHONE_PLACEMENT_TIP"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

/**
 * Card for toggling and configuring deceptive fake direction flashes.
 */
@Composable
internal fun DeceptiveCuesCard(
    isDrillActive: Boolean,
    config: DrillConfig,
    onFakeToggle: (Boolean) -> Unit,
    onFakeDurationChange: (Long) -> Unit,
    onFakeVarianceToggle: (Boolean) -> Unit,
    onFakeVarianceChange: (Long) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.switchRow(
                    value = config.fakeCuesEnabled,
                    enabled = !isDrillActive,
                    onValueChange = onFakeToggle
                ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.FlashOn,
                        contentDescription = null,
                        tint = if (config.fakeCuesEnabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Deceptive / Fake Cues",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        MutedText(
                            text = "Briefly flashes a false direction",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Switch(
                    checked = config.fakeCuesEnabled,
                    onCheckedChange = null,
                    enabled = !isDrillActive
                )
            }

            AnimatedVisibility(visible = config.fakeCuesEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // --- BASE FAKE DURATION ---
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Base Fake Duration:",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${config.fakeDurationMs} ms",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        SliderStepper(
                            value = config.fakeDurationMs.toFloat(),
                            onValueChange = { onFakeDurationChange(it.toLong()) },
                            range = 1f..1000f,
                            step = 25f,
                            enabled = !isDrillActive,
                            stopAtEnds = true
                        )
                    }

                    HorizontalDivider()

                    // --- FAKE VARIANCE SETTINGS ---
                    Row(
                        modifier = Modifier.switchRow(
                            value = config.fakeVarianceEnabled,
                            enabled = !isDrillActive,
                            onValueChange = onFakeVarianceToggle
                        ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Random Fake Variance",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Switch(
                            checked = config.fakeVarianceEnabled,
                            onCheckedChange = null,
                            enabled = !isDrillActive
                        )
                    }

                    AnimatedVisibility(visible = config.fakeVarianceEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Variance Window:",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "0 to ${config.fakeVarianceMs} ms",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            SliderStepper(
                                value = config.fakeVarianceMs.toFloat(),
                                onValueChange = { onFakeVarianceChange(it.toLong()) },
                                range = DrillTiming.MIN_FAKE_VARIANCE_MILLIS.toFloat()..DrillTiming.MAX_FAKE_VARIANCE_MILLIS.toFloat(),
                                step = 50f,
                                steps = 8, // Snaps to 50 ms between the ends.
                                enabled = !isDrillActive
                            )
                        }
                    }
                }
            }
        }
    }
}
