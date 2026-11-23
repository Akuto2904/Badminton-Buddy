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
 * ViewModel managing YouTube tutorial video loading and caching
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
     * If the network fails, quota is exceeded, or no API key is set, only cached videos are shown; with
     * no cache the list stays empty and the screen shows an internet-required notice and the written guide
     * (see [TutorialLoadPolicy]).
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
            val saved = cached?.videos.orEmpty()
            videoList = saved

            if (apiKey.isBlank()) {
                apply(TutorialLoadPolicy.withoutApiKey(saved))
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
                    } else {
                        apply(TutorialLoadPolicy.afterEmptyResults(saved))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (activeRequest == requestKey) {
                    apply(TutorialLoadPolicy.afterFailure(saved))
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

    private fun apply(outcome: TutorialLoadOutcome) {
        videoList = outcome.videos
        errorMessage = outcome.message
    }

    private companion object {
        const val TUTORIAL_CACHE_TTL_MILLIS = 24L * 60L * 60L * 1_000L
    }

    override fun onCleared() {
        searchJob?.cancel()
        apiClient.close()
        super.onCleared()
    }
}

/** What the Technique video screen shows after a load attempt. */
internal data class TutorialLoadOutcome(val videos: List<YouTubeVideoItem>, val message: String?)

/**
 * Decides what to show when online tutorials can't be fetched. Only previously cached videos are
 * ever shown; there is no bundled video list. With nothing cached the list is empty, and the screen
 * shows the internet-required notice plus the written technique guide.
 */
internal object TutorialLoadPolicy {
    const val INTERNET_REQUIRED_MESSAGE =
        "Video tutorials need an internet connection. The written technique guide below works offline."
    const val SAVED_TUTORIALS_MESSAGE = "Offline mode: showing saved tutorials."
    const val NO_NEW_RESULTS_MESSAGE = "No new tutorials were returned. Showing saved tutorials."
    const val REFRESH_FAILED_MESSAGE = "Couldn't refresh tutorials. Showing saved tutorials."

    fun withoutApiKey(cached: List<YouTubeVideoItem>) = savedOrNotice(cached, SAVED_TUTORIALS_MESSAGE)

    fun afterEmptyResults(cached: List<YouTubeVideoItem>) = savedOrNotice(cached, NO_NEW_RESULTS_MESSAGE)

    fun afterFailure(cached: List<YouTubeVideoItem>) = savedOrNotice(cached, REFRESH_FAILED_MESSAGE)

    private fun savedOrNotice(cached: List<YouTubeVideoItem>, savedMessage: String) =
        if (cached.isEmpty()) {
            TutorialLoadOutcome(emptyList(), INTERNET_REQUIRED_MESSAGE)
        } else {
            TutorialLoadOutcome(cached, savedMessage)
        }
}
