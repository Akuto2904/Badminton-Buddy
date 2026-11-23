package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private data class TechniqueCategory(val title: String, val subtitle: String)

/** Static, so it is built once rather than on every recomposition. */
private val categories = listOf(
    TechniqueCategory("Serving", "High serve, low serve, and flick serve."),
    TechniqueCategory("Court Movement", "Move efficiently between base and corners."),
    TechniqueCategory("Positioning", "Find effective singles and doubles court positions."),
    TechniqueCategory("Shot Selection", "Choose clears, drops, smashes, and net shots.")
)

@Composable
fun TechniqueScreen(onCategorySelected: (String) -> Unit) {
    val repository = DatabaseProvider.repository
    val savedSections by remember(repository) {
        repository?.observeSavedTrainingSections() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val savedIds = remember(savedSections) { savedSections.mapTo(HashSet()) { it.sectionId } }
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Technique & training",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Choose a topic to browse videos and save useful sections.",
                    style = MaterialTheme.typography.bodyLarge
                )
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
                        ) { onCategorySelected(category.title) },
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
