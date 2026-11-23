package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Equipment guide: pick a skill level, budget tier and category, and only the single matching
 * recommendation is shown. Other tiers, categories and long-form notes stay hidden until changed.
 */
@Composable
fun EquipmentScreen(onBack: () -> Unit, initialSection: String = equipmentSections.first()) {
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val budgetLabel by SettingsRepository.equipmentBudget.collectAsState()
    val budget = BudgetTier.fromLabel(budgetLabel)
    var selectedSection by rememberSaveable(initialSection) { mutableStateOf(initialSection) }
    val recommendation = remember(selectedSection, skillLevel, budget) {
        focusedRecommendation(selectedSection, skillLevel, budget)
    }
    val advice = remember(selectedSection, skillLevel) { adviceFor(selectedSection, skillLevel) }
    val bookmark = rememberEquipmentBookmark(selectedSection, skillLevel, advice)
    val readAloud = rememberReadAloudController()
    // Changing category, tier or level replaces the card, so stop reading the old one.
    LaunchedEffect(recommendation) { readAloud.stop() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppBackButton(onClick = onBack)
                    Eyebrow("EQUIPMENT GUIDE", MaterialTheme.colorScheme.primary)
                }
                Text("Find your right fit.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorRow("Skill level", SettingsRepository.SKILL_LEVELS, skillLevel, { it }) {
                        SettingsRepository.setSkillLevel(it)
                    }
                    HorizontalDivider()
                    SelectorRow("Budget", BudgetTier.entries, budget, { it.label }) {
                        SettingsRepository.setEquipmentBudget(it.label)
                    }
                    HorizontalDivider()
                    SelectorRow("Category", equipmentSections, selectedSection, ::sectionLabel) {
                        selectedSection = it
                    }
                }
            }
        }
        item(key = "focused-${recommendation.section}-${recommendation.skillLevel}-${recommendation.tier.name}") {
            FocusedRecommendationCard(
                recommendation,
                saved = bookmark.saved,
                onToggleSaved = bookmark.toggle,
                readAloud = readAloud
            )
        }
    }
}

/** Saved-bookmark / legacy route for one section: same focused view with that category preselected. */
@Composable
fun EquipmentGuideScreen(
    section: String,
    onBack: () -> Unit
) {
    EquipmentScreen(onBack = onBack, initialSection = section)
}

@Composable
private fun <T> SelectorRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) }
            )
        }
    }
}

/** The one matching recommendation for the current selection. */
@Composable
private fun FocusedRecommendationCard(
    recommendation: FocusedRecommendation,
    saved: Boolean,
    onToggleSaved: () -> Unit,
    readAloud: ReadAloudController
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (recommendation.general != null) {
                    Pill("All budgets", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    TierBadge(recommendation.tier)
                }
                Text(
                    "${sectionLabel(recommendation.section)} • ${recommendation.skillLevel}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                SavedSectionBookmarkButton(
                    saved = saved,
                    itemLabel = "${sectionLabel(recommendation.section)} advice",
                    onClick = onToggleSaved
                )
            }
            val text = recommendation.general ?: recommendation.note
            if (text != null) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
            recommendation.options.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(option.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(option.profile, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(option.benefit, style = MaterialTheme.typography.bodyMedium)
                }
            }
            recommendation.keyPoint?.let { keyPoint ->
                HorizontalDivider()
                Text(keyPoint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ReadAloudButton(
                controller = readAloud,
                key = "equipment",
                subject = "this ${sectionLabel(recommendation.section).lowercase()} recommendation"
            ) { recommendation.spokenText(sectionLabel(recommendation.section)) }
        }
    }
}

private class EquipmentBookmark(val saved: Boolean, val toggle: () -> Unit)

@Composable
private fun rememberEquipmentBookmark(section: String, skillLevel: String, advice: TailoredAdvice): EquipmentBookmark {
    val repository = DatabaseProvider.repository
    val savedSections by remember(repository) {
        repository?.observeSavedTrainingSections() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val sectionId = equipmentBookmarkId(section, skillLevel)
    val isSaved = savedSections.any { it.sectionId == sectionId }
    return EquipmentBookmark(isSaved) {
        scope.launch {
            repository?.toggleSavedTrainingSection(
                sectionId = sectionId,
                category = "Equipment • $section",
                title = "$section • $skillLevel",
                subtitle = advice.playstyle,
                currentlySaved = isSaved
            )
        }
    }
}

/** Graduated intensity keeps tiers distinct while staying inside the app's colour scheme. */
@Composable
private fun TierBadge(tier: BudgetTier) {
    val colors = MaterialTheme.colorScheme
    when (tier) {
        BudgetTier.VALUE -> Pill(tier.label, colors.surfaceVariant, colors.onSurfaceVariant)
        BudgetTier.BALANCED -> Pill(tier.label, colors.primaryContainer, colors.onPrimaryContainer)
        BudgetTier.PREMIUM -> Pill(tier.label, colors.primary, colors.onPrimary)
    }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Text(
            text.uppercase(),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun Eyebrow(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color)
}

private fun sectionLabel(section: String): String = when (section) {
    "Strings & Tension" -> "Strings"
    "Grip Types" -> "Grips"
    else -> section
}
