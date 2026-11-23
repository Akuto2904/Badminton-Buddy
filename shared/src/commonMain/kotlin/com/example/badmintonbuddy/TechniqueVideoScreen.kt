package com.example.badmintonbuddy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.SavedTrainingSection
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun TechniqueVideoScreen(
    category: String,
    apiKey: String,
    onBack: () -> Unit,
    initialVideoId: String? = null
) {
    val viewModel: TechniqueViewModel = viewModel(key = "technique-video") {
        TechniqueViewModel(apiKey)
    }
    val query = queryForCategory(category)
    val videos = viewModel.videoList
    val repository = DatabaseProvider.repository
    val savedSections by remember(repository) {
        repository?.observeSavedTrainingSections()
            ?: flowOf(emptyList<SavedTrainingSection>())
    }.collectAsState(initial = emptyList())
    val savedIds = remember(savedSections) { savedSections.mapTo(HashSet()) { it.sectionId } }
    val scope = rememberCoroutineScope()
    var selectedVideoId by rememberSaveable(category) { mutableStateOf<String?>(initialVideoId) }
    val selectedVideo = remember(videos, selectedVideoId) {
        videos.firstOrNull { it.id.videoId == selectedVideoId }
    }
    val listState = rememberLazyListState()
    val isOnline = rememberIsOnline()
    val guide = remember(category) { TechniqueGuides.forCategory(category) }
    var wasOffline by remember { mutableStateOf(false) }

    LaunchedEffect(query, category) {
        viewModel.loadVideos(query, category)
    }

    // Refresh the list automatically once the connection comes back.
    LaunchedEffect(isOnline) {
        if (!isOnline) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            viewModel.retryVideos()
        }
    }

    LaunchedEffect(videos, initialVideoId) {
        if (selectedVideoId == null && !initialVideoId.isNullOrBlank()) {
            selectedVideoId = initialVideoId
        }
    }

    LaunchedEffect(selectedVideo) {
        if (selectedVideo != null) listState.scrollToItem(0)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppBackButton(onClick = onBack)
            Text(
                category,
                Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        when {
            videos.isEmpty() && viewModel.isLoading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            videos.isEmpty() -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isOnline) {
                    item {
                        Text(
                            viewModel.errorMessage ?: "No tutorials are available yet.",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    item {
                        Button(onClick = viewModel::retryVideos) { Text("Retry") }
                    }
                } else {
                    item { OfflineVideoNotice(onRetry = viewModel::retryVideos) }
                }
                // No bundled videos: with nothing cached, the written explanation is what's shown.
                guide?.let { item { TechniqueGuideCard(it, startExpanded = true) } }
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (viewModel.isLoading) {
                    item(key = "tutorial-refreshing") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator()
                            Text(
                                "Refreshing tutorials…",
                                modifier = Modifier.padding(start = 12.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else {
                    viewModel.errorMessage?.let { message ->
                        item(key = "tutorial-cache-message") {
                            Text(
                                message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                if (!isOnline && selectedVideo == null) {
                    item(key = "offline-notice") { OfflineVideoNotice(onRetry = viewModel::retryVideos) }
                }
                selectedVideo?.let { video ->
                    item(key = "player-${video.id.videoId}") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    video.snippet.title,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                val sectionId = "technique-video:${video.id.videoId ?: video.snippet.title}"
                                SavedSectionBookmarkButton(saved = sectionId in savedIds, itemLabel = video.snippet.title) {
                                    scope.launch {
                                        repository?.toggleSavedTrainingSection(
                                            sectionId = sectionId,
                                            category = category,
                                            title = video.snippet.title,
                                            subtitle = video.snippet.description,
                                            currentlySaved = sectionId in savedIds
                                        )
                                    }
                                }
                            }
                            if (isOnline) {
                                YouTubePlayer(
                                    videoId = video.id.videoId.orEmpty(),
                                    title = video.snippet.title,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                OfflineVideoNotice(onRetry = viewModel::retryVideos)
                            }
                        }
                    }
                }
                // Written explanation only while offline, alongside the offline notice.
                if (!isOnline) {
                    guide?.let {
                        item(key = "technique-guide") { TechniqueGuideCard(it, startExpanded = true) }
                    }
                }
                items(videos, key = { it.id.videoId.orEmpty() }) { video ->
                    val sectionId = "technique-video:${video.id.videoId ?: video.snippet.title}"
                    val isSaved = sectionId in savedIds
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).clickable(
                                    onClickLabel = if (isOnline) "Play video" else "Select video",
                                    role = Role.Button
                                ) { selectedVideoId = video.id.videoId },
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    video.snippet.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    video.snippet.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (isOnline) "Tap to play" else "Needs internet to play",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            SavedSectionBookmarkButton(saved = isSaved, itemLabel = video.snippet.title) {
                                scope.launch {
                                    repository?.toggleSavedTrainingSection(
                                        sectionId = sectionId,
                                        category = category,
                                        title = video.snippet.title,
                                        subtitle = video.snippet.description,
                                        currentlySaved = isSaved
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun queryForCategory(category: String): String = when (category) {
    "Serving" -> "badminton serving tutorial high serve low serve"
    "Court Movement" -> "badminton footwork drills court movement"
    "Positioning" -> "badminton singles doubles court positioning tutorial"
    "Shot Selection" -> "badminton shot selection clears drops smashes net shots"
    else -> "badminton $category tutorial"
}
