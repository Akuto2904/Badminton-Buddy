package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * ViewModel managing YouTube tutorial video loading, caching, and fallback resolution
 * for badminton technique categories.
 *
 * @property apiKey Optional YouTube Data API key for fetching online tutorials.
 */
class TechniqueViewModel(
    private val apiKey: String
) : ViewModel() {
    private val apiClient = YouTubeApiClient(apiKey)
    private var searchJob: Job? = null
    private var activeRequest: String? = null
    private var lastQuery: String? = null
    private var lastCategory: String? = null

    var videoList by mutableStateOf<List<YouTubeVideoItem>>(emptyList())
        private set

    var isLoading by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    /**
     * Loads tutorial videos for the specified query and category.
     *
     * Prioritizes SQLDelight database cache, then attempts online API search if the cache is stale.
     * If network fails, quota is exceeded, or no API key is set, seamlessly falls back to pre-configured
     * verified tutorial videos to guarantee reliability during live demonstrations.
     *
     * @param query Search query terms for YouTube API.
     * @param category Technique category name.
     */
    fun loadVideos(query: String, category: String) {
        val requestKey = "$category|$query"
        if (
            activeRequest == requestKey &&
            (isLoading || videoList.isNotEmpty() || errorMessage != null)
        ) {
            return
        }

        activeRequest = requestKey
        lastQuery = query
        lastCategory = category
        searchJob?.cancel()
        videoList = emptyList()
        errorMessage = null

        searchJob = viewModelScope.launch {
            isLoading = true
            val repository = DatabaseProvider.repository
            val cached = runCatching {
                repository?.loadCachedTutorialVideos(category)
            }.getOrNull()

            if (activeRequest != requestKey) return@launch
            cached?.videos?.takeIf { it.isNotEmpty() }?.let { videoList = it }

            val fallback = fallbackVideos[category] ?: fallbackVideos["Serving"].orEmpty()

            if (apiKey.isBlank()) {
                if (videoList.isEmpty()) {
                    videoList = fallback
                    errorMessage = "Offline mode: showing verified tutorial list."
                } else {
                    errorMessage = "Offline mode: showing saved tutorials."
                }
                isLoading = false
                return@launch
            }

            val cachedAge = cached?.cachedAtMillis?.let { currentTimeMillis() - it }
            if (cachedAge != null && cachedAge in 0..TUTORIAL_CACHE_TTL_MILLIS) {
                isLoading = false
                return@launch
            }

            try {
                val results = apiClient.searchVideos(query)
                if (activeRequest == requestKey) {
                    if (results.isNotEmpty()) {
                        videoList = results
                        runCatching { repository?.cacheTutorialVideos(category, results) }
                        errorMessage = null
                    } else if (videoList.isNotEmpty()) {
                        errorMessage = "No new tutorials were returned. Showing saved tutorials."
                    } else {
                        videoList = fallback
                        errorMessage = "Showing verified fallback tutorials."
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (activeRequest == requestKey) {
                    if (videoList.isEmpty()) {
                        videoList = fallback
                        errorMessage = "Couldn't load online tutorials. Showing verified offline tutorials."
                    } else {
                        errorMessage = "Couldn't refresh tutorials. Showing saved tutorials."
                    }
                }
            } finally {
                if (activeRequest == requestKey) {
                    isLoading = false
                }
            }
        }
    }

    /**
     * Retries video loading for the last requested category.
     */
    fun retryVideos() {
        val query = lastQuery ?: return
        val category = lastCategory ?: return
        activeRequest = null
        loadVideos(query, category)
    }

    private companion object {
        const val TUTORIAL_CACHE_TTL_MILLIS = 24L * 60L * 60L * 1_000L

        val fallbackVideos: Map<String, List<YouTubeVideoItem>> = mapOf(
            "Serving" to listOf(
                YouTubeVideoItem(
                    id = YouTubeVideoId("DJaPHX0AwjA"),
                    snippet = YouTubeVideoSnippet(
                        title = "Singles Forehand Low and High Serve In Badminton",
                        description = "Learn proper grip, stance, and execution for consistent forehand high serves and backhand low serves."
                    )
                ),
                YouTubeVideoItem(
                    id = YouTubeVideoId("O4X0LL7t2ys"),
                    snippet = YouTubeVideoSnippet(
                        title = "Perfect Badminton Low Serve Every Time",
                        description = "Step-by-step technique to keep your low serve tight over the net and eliminate attackable lifts."
                    )
                )
            ),
            "Court Movement" to listOf(
                YouTubeVideoItem(
                    id = YouTubeVideoId("a7ajExQKOvY"),
                    snippet = YouTubeVideoSnippet(
                        title = "6 Corners Footwork for Badminton (Basic)",
                        description = "Key 6-corner footwork patterns, split-step timing, and recovery movement for singles and doubles."
                    )
                ),
                YouTubeVideoItem(
                    id = YouTubeVideoId("N1XrzI4Gpo8"),
                    snippet = YouTubeVideoSnippet(
                        title = "Basic Footwork 6 Corners - Badminton Tutorial",
                        description = "Improve court coverage speed, balance on deceleration, and push-off power."
                    )
                )
            ),
            "Positioning" to listOf(
                YouTubeVideoItem(
                    id = YouTubeVideoId("701uhoUY5fY"),
                    snippet = YouTubeVideoSnippet(
                        title = "Proper Badminton Doubles Positioning",
                        description = "Understand attacking front/back formation versus defensive side-by-side positioning."
                    )
                ),
                YouTubeVideoItem(
                    id = YouTubeVideoId("XcM2SsgXNg8"),
                    snippet = YouTubeVideoSnippet(
                        title = "Doubles Rotation - Why, When and How To Rotate",
                        description = "Seamless position switching when transitioning from defence to attack in fast-paced doubles rallies."
                    )
                )
            ),
            "Shot Selection" to listOf(
                YouTubeVideoItem(
                    id = YouTubeVideoId("4E3Uqc7HflQ"),
                    snippet = YouTubeVideoSnippet(
                        title = "7 Tactical Advice for Singles Players",
                        description = "When to play attacking drops versus defensive high clears to control the rally tempo."
                    )
                ),
                YouTubeVideoItem(
                    id = YouTubeVideoId("LDQpBoOFHx0"),
                    snippet = YouTubeVideoSnippet(
                        title = "Masterclass: How to Play the Net Drop (Net Spin)",
                        description = "Mastering tight tumbling net shots and slice drop variations to draw weak returns."
                    )
                )
            )
        )
    }

    override fun onCleared() {
        searchJob?.cancel()
        apiClient.close()
        super.onCleared()
    }
}
