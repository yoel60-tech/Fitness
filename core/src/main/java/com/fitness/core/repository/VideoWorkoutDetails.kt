package com.fitness.core.repository

import java.net.URI

data class VideoWorkoutDetails(val title: String, val url: String, val durationSeconds: Int?)

fun youtubeVideoId(raw: String): String? = runCatching {
    val uri = URI(raw.trim())
    if (uri.scheme !in listOf("https", "http") || uri.userInfo != null) return null
    val host = uri.host?.lowercase() ?: return null
    val id = when (host) {
        "youtu.be" -> uri.path.trim('/').substringBefore('/')
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" -> when {
            uri.path == "/watch" -> uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.substringAfter("v=")
            uri.path.startsWith("/shorts/") || uri.path.startsWith("/embed/") || uri.path.startsWith("/live/") -> uri.path.split('/').getOrNull(2)
            else -> null
        }
        else -> null
    }
    id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
}.getOrNull()
