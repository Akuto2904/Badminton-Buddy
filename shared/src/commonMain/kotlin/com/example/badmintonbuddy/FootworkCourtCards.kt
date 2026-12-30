package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Visual badminton court representation with a 3x2 grid of zones:
 * Front-Left, Front-Right, Middle-Left, Middle-Right, Back-Left, Back-Right.
 */
@Composable
internal fun BadmintonCourtCard(
    isDrillActive: Boolean,
    currentDirection: CourtDirection?,
    isFakeActive: Boolean,
    selectedDirections: Set<CourtDirection>,
    onToggleDirection: (CourtDirection) -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Badminton Court Map",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                MutedText(
                    text = if (isDrillActive) "Active Drill" else "Tap a zone to toggle",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Net marker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "  NET  ",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Net at the top: front, middle, then back row.
                    CourtDirection.entries.chunked(2).forEach { (left, right) ->
                        CourtRow(
                            left = left,
                            right = right,
                            currentDirection = currentDirection,
                            isFakeActive = isFakeActive,
                            selectedDirections = selectedDirections,
                            isDrillActive = isDrillActive,
                            onToggle = onToggleDirection
                        )
                    }

                    // Baseline marker
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(),
                        thickness = 2.dp,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        text = "REAR BASELINE",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CourtRow(
    left: CourtDirection,
    right: CourtDirection,
    currentDirection: CourtDirection?,
    isFakeActive: Boolean,
    selectedDirections: Set<CourtDirection>,
    isDrillActive: Boolean,
    onToggle: (CourtDirection) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CourtZoneBox(
            direction = left,
            modifier = Modifier.weight(1f),
            isActive = currentDirection == left,
            isFake = isFakeActive && currentDirection == left,
            isSelected = selectedDirections.contains(left),
            isDrillActive = isDrillActive,
            onClick = { onToggle(left) }
        )
        CourtZoneBox(
            direction = right,
            modifier = Modifier.weight(1f),
            isActive = currentDirection == right,
            isFake = isFakeActive && currentDirection == right,
            isSelected = selectedDirections.contains(right),
            isDrillActive = isDrillActive,
            onClick = { onToggle(right) }
        )
    }
}

@Composable
private fun CourtZoneBox(
    direction: CourtDirection,
    modifier: Modifier = Modifier,
    isActive: Boolean,
    isFake: Boolean,
    isSelected: Boolean,
    isDrillActive: Boolean,
    onClick: () -> Unit
) {
    val naming = cornerNaming()
    val backgroundColor = when {
        isFake -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }

    val contentColor = when {
        isFake -> MaterialTheme.colorScheme.onError
        isActive -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }

    val border = when {
        isFake -> BorderStroke(2.dp, MaterialTheme.colorScheme.error)
        isActive -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(naming.name(direction))
                    when {
                        isFake -> append(", fake direction")
                        isActive -> append(", active drill target")
                        isSelected -> append(", selected zone")
                        else -> append(", unselected zone")
                    }
                    if (isDrillActive) {
                        append(", selection unavailable during the drill")
                    } else {
                        append(", double tap to toggle")
                    }
                }
                role = Role.Button
            }
            .clickable(enabled = !isDrillActive, onClick = onClick),
        color = backgroundColor,
        border = border,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = naming.name(direction),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (isActive || isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = contentColor
                )
                Text(
                    text = naming.shortName(direction),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f)
                )
            }

            if (isActive) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Direction arrow toward ${naming.name(direction)}",
                    modifier = Modifier
                        .size(24.dp)
                        .rotate(direction.rotationDegrees),
                    tint = contentColor
                )
            } else if (isSelected && !isDrillActive) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Direction customisation with 1-tap presets and custom individual toggles.
 */
@Composable
internal fun DirectionCustomizationCard(
    isDrillActive: Boolean,
    selectedDirections: Set<CourtDirection>,
    onSelectPreset: (Set<CourtDirection>) -> Unit,
    onToggleDirection: (CourtDirection) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Direction Selection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "${selectedDirections.size} / 6 Active",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selectedDirections.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Quick Presets:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Preset filter chips
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "All 6" to CourtDirection.ALL,
                    sideLabel(0) to CourtDirection.LEFT_SIDE,
                    sideLabel(1) to CourtDirection.RIGHT_SIDE,
                    "4 Corners" to CourtDirection.FOUR_CORNERS,
                    "Front Only" to CourtDirection.FRONT_ONLY,
                    "Middle Only" to CourtDirection.MIDDLE_ONLY,
                    "Back Only" to CourtDirection.BACK_ONLY
                ).forEach { (label, corners) ->
                    PresetChip(label, isDrillActive, selectedDirections == corners) { onSelectPreset(corners) }
                }
            }

            HorizontalDivider()

            Text(
                text = "Individual Zone Toggles:",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val naming = cornerNaming()
                CourtDirection.entries.forEach { direction ->
                    val isChecked = selectedDirections.contains(direction)
                    FilterChip(
                        selected = isChecked,
                        onClick = { if (!isDrillActive) onToggleDirection(direction) },
                        enabled = !isDrillActive,
                        label = { Text(naming.name(direction)) },
                        leadingIcon = if (isChecked) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null
                    )
                }
            }
        }
    }
}

/** "Left Side Only", or "Backhand Side Only" with forehand/backhand labels. */
@Composable
private fun sideLabel(col: Int): String {
    val naming = cornerNaming()
    val corner = CourtDirection.entries.first { it.col == col }
    return "${naming.name(corner).substringAfter('-')} Side Only"
}

@Composable
private fun PresetChip(
    label: String,
    disabled: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        enabled = !disabled,
        label = { Text(label) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            labelColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        ),
        border = AssistChipDefaults.assistChipBorder(
            enabled = !disabled,
            borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    )
}
