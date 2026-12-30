package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.badmintonbuddy.db.SavedTrainingSection
import kotlinx.coroutines.launch

/** Saved items: drill setups and favourite guides. The value is kept from when it was called "Saved Bookmarks". */
const val SAVED_ITEMS_DESTINATION = "Saved Bookmarks"

/** Removes favourites. The work outlives the screen, because it starts as the screen closes. */
class SavedItemsViewModel : ViewModel() {
    fun removeFavourite(sectionId: String) {
        val repository = DatabaseProvider.repository ?: return
        viewModelScope.launch {
            runCatching { repository.removeSavedTrainingSection(sectionId) }
                .onFailure { logWarning("SavedItems", "Unable to remove favourite: ${it.message}") }
        }
    }
}

/** Saved drill setups and favourite guides. Tap one to use it; "⋮" removes it. */
@Composable
fun SavedItemsScreen(
    onBack: () -> Unit,
    onPresetSelected: () -> Unit,
    onSectionSelected: (SavedTrainingSection) -> Unit
) {
    val setups by rememberStored(emptyList()) { observeDrillPresets() }
    val favourites by rememberStored(emptyList()) { observeSavedTrainingSections() }
    val footworkViewModel: FootworkViewModel = viewModel(key = "footwork") { FootworkViewModel() }
    val savedItemsViewModel: SavedItemsViewModel = viewModel(key = "saved-items") { SavedItemsViewModel() }
    val naming = cornerNaming()
    val removedSetups = rememberRemovals(footworkViewModel::deleteSavedPreset)
    val removedFavourites = rememberRemovals(savedItemsViewModel::removeFavourite)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Saved items", onBack) }
        item { SectionLabel("DRILL SETUPS", Modifier.semantics { heading() }) }
        item {
            if (setups.isEmpty()) {
                MutedText("No saved setups yet. On the Train tab, tap Saved setups to keep the one you're using.")
            } else {
                RowsCard(setups) { setup ->
                    SavedSetupRow(
                        preset = setup,
                        naming = naming,
                        removals = removedSetups,
                        onLoad = {
                            footworkViewModel.loadPreset(setup)
                            onPresetSelected()
                        }
                    )
                }
            }
        }
        item { SectionLabel("FAVOURITE GUIDES", Modifier.semantics { heading() }) }
        item {
            if (favourites.isEmpty()) {
                MutedText("No favourites yet. Tap the bookmark on a technique or equipment guide.")
            } else {
                RowsCard(favourites) { guide ->
                    if (guide.sectionId in removedFavourites.ids) {
                        RemovedRow(guide.title, onUndo = { removedFavourites.undo(guide.sectionId) })
                    } else {
                        PickRow(
                            title = guide.title,
                            detail = guide.subtitle,
                            pickLabel = "open this guide",
                            actions = listOf("Remove" to { removedFavourites.remove(guide.sectionId) }),
                            onPick = { onSectionSelected(guide) }
                        )
                    }
                }
            }
        }
    }
}
