package com.example.badmintonbuddy

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Searches the YouTube Data API for tutorials. */
class YouTubeApiClient(
    private val apiKey: String,
    private val client: HttpClient = HttpClient {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            })
        }
    }
) {
    suspend fun searchVideos(query: String): List<YouTubeVideoItem> {
        require(apiKey.isNotBlank()) { "YouTube API key is not configured." }
        val response: YouTubeSearchResponse = client.get(SEARCH_URL) {
            parameter("part", "snippet")
            parameter("q", query)
            parameter("type", "video")
            parameter("maxResults", 10)
            parameter("videoEmbeddable", "true")
            parameter("key", apiKey)
        }.body()
        return response.items
            .filter { !it.id.videoId.isNullOrBlank() }
            .map { item ->
                item.copy(
                    snippet = item.snippet.copy(
                        title = item.snippet.title.decodeHtmlEntities(),
                        description = item.snippet.description.decodeHtmlEntities()
                    )
                )
            }
    }

    fun close() = client.close()

    private companion object {
        const val SEARCH_URL = "https://www.googleapis.com/youtube/v3/search"
    }
}
