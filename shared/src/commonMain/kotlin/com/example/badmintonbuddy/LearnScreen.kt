package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class TechniqueCategory(val title: String, val subtitle: String)

/** Static, so it is built once rather than on every recomposition. */
private val categories = listOf(
    TechniqueCategory("Serving", "High serve, low serve, and flick serve."),
    TechniqueCategory("Court Movement", "Move efficiently between base and corners."),
    TechniqueCategory("Positioning", "Find effective singles and doubles court positions."),
    TechniqueCategory("Shot Selection", "Choose clears, drops, smashes, and net shots.")
)

/** The Learn tab: equipment and rules, then the technique topics with their videos. [onOpen] takes a destination. */
@Composable
fun LearnScreen(onOpen: (String) -> Unit) {
    val repository = DatabaseProvider.repository
    val savedSections by rememberStored(emptyList()) { observeSavedTrainingSections() }
    val savedIds = remember(savedSections) { savedSections.mapTo(HashSet()) { it.sectionId } }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    ScrollToTopOnReselect(list)

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TabTitle("Learn")
        }
        item {
            TileGrid(
                listOf(
                    TileItem("Equipment", Icons.Default.SportsTennis) { onOpen(EQUIPMENT_DESTINATION) },
                    TileItem("Rules", Icons.AutoMirrored.Filled.MenuBook) { onOpen(RULES_DESTINATION) }
                )
            )
        }
        item {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("TECHNIQUE", Modifier.semantics { heading() })
                MutedText("Choose a topic to browse videos and save useful sections.")
            }
        }
        items(categories, key = { it.title }) { category ->
            val sectionId = "technique-category:${category.title}"
            val isSaved = sectionId in savedIds
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).clickable(
                            onClickLabel = "Browse ${category.title} tutorials",
                            role = Role.Button
                        ) { onOpen(TechniqueDestination(category.title).destination) },
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(category.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(category.subtitle, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Browse tutorials",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    SavedSectionBookmarkButton(saved = isSaved, itemLabel = category.title) {
                        scope.launch {
                            repository?.toggleSavedTrainingSection(
                                sectionId = sectionId,
                                category = category.title,
                                title = category.title,
                                subtitle = category.subtitle,
                                currentlySaved = isSaved
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Bookmark toggle. [itemLabel] names what is being saved for TalkBack. */
@Composable
internal fun SavedSectionBookmarkButton(saved: Boolean, itemLabel: String? = null, onClick: () -> Unit) {
    val item = itemLabel?.takeIf { it.isNotBlank() } ?: "item"
    IconButton(onClick = onClick) {
        Icon(
            imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
            contentDescription = if (saved) "Remove $item from saved" else "Save $item to favourites",
            tint = MaterialTheme.colorScheme.primary
        )
    }
}
