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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.launch

/**
 * Videos for one category, with its written guide while offline. [initialVideoId] opens straight on a
 * bookmarked video.
 */
@Composable
fun TechniqueVideoScreen(
    category: String,
    apiKey: String,
    onBack: () -> Unit,
    initialVideoId: String? = null
) {
    val viewModel: TechniqueViewModel = viewModel(key = "technique-video:$category") {
        TechniqueViewModel(apiKey)
    }
    val query = queryForCategory(category)
    val videos = viewModel.videoList
    val savedSections by rememberStored(emptyList()) { observeSavedTrainingSections() }
    val savedIds = remember(savedSections) { savedSections.mapTo(HashSet()) { it.sectionId } }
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
        ScreenHeader(category, onBack, Modifier.fillMaxWidth().padding(16.dp))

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
                                VideoBookmarkButton(video, category, savedIds)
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
                            VideoBookmarkButton(video, category, savedIds)
                        }
                    }
                }
                item(key = "youtube-terms") {
                    LinkedText("Videos from YouTube. " to null, "YouTube Terms of Service" to YOUTUBE_TERMS_URL, " and " to null, "Google Privacy Policy" to GOOGLE_PRIVACY_URL, "." to null)
                }
            }
        }
    }
}

/** Opens a topic's videos, straight on one of them if [videoId] is given. */
internal data class TechniqueDestination(val category: String, val videoId: String? = null) {
    val destination: String get() = PREFIX + category + videoId?.let { "$VIDEO$it" }.orEmpty()

    companion object {
        private const val PREFIX = "technique:"
        private const val VIDEO = "|"

        fun from(destination: String): TechniqueDestination? {
            if (!destination.startsWith(PREFIX)) return null
            val (category, video) = destination.removePrefix(PREFIX).let { it.substringBefore(VIDEO) to it.substringAfter(VIDEO, "") }
            return TechniqueDestination(category, video.ifEmpty { null })
        }
    }
}

/** Bookmarks of videos are saved under this prefix and the YouTube video ID. */
internal const val VIDEO_BOOKMARK_PREFIX = "technique-video:"

@Composable
private fun VideoBookmarkButton(video: YouTubeVideoItem, category: String, savedIds: Set<String>) {
    val scope = rememberCoroutineScope()
    val title = video.snippet.title
    val sectionId = VIDEO_BOOKMARK_PREFIX + (video.id.videoId ?: title)
    val saved = sectionId in savedIds
    SavedSectionBookmarkButton(saved = saved, itemLabel = title) {
        scope.launch {
            DatabaseProvider.repository?.toggleSavedTrainingSection(
                sectionId = sectionId,
                category = category,
                title = title,
                subtitle = video.snippet.description,
                currentlySaved = saved
            )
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
