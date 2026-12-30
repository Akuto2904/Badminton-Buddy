package com.example.badmintonbuddy

import kotlinx.serialization.Serializable

@Serializable
data class YouTubeSearchResponse(
    val items: List<YouTubeVideoItem> = emptyList()
)

@Serializable
data class YouTubeVideoItem(
    val id: YouTubeVideoId = YouTubeVideoId(),
    val snippet: YouTubeVideoSnippet = YouTubeVideoSnippet()
)

@Serializable
data class YouTubeVideoId(
    val videoId: String? = null
)

@Serializable
data class YouTubeVideoSnippet(
    val title: String = "",
    val description: String = "",
    val thumbnails: YouTubeThumbnails = YouTubeThumbnails()
)

@Serializable
data class YouTubeThumbnails(
    val medium: YouTubeThumbnail? = null,
    val high: YouTubeThumbnail? = null
)

@Serializable
data class YouTubeThumbnail(
    val url: String = ""
)

/** YouTube returns titles with HTML codes such as "&amp;"; this turns them back into characters. */
fun String.decodeHtmlEntities(): String = this
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&apos;", "'")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")
