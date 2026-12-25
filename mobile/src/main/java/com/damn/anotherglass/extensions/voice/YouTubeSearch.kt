package com.damn.anotherglass.extensions.voice

import android.net.Uri
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Finds the best matching music videos through the official YouTube Data API. Blocking. */
object YouTubeSearch {

    private const val TIMEOUT_MS = 8000

    // YouTube's "Music" video category
    private const val CATEGORY_MUSIC = "10"

    data class Video(val id: String, val title: String, val channel: String)

    /** Returns matching videos, best first. */
    @Throws(IOException::class)
    fun findMusic(query: String, apiKey: String): List<Video> {
        val json = get(
            apiKey, "search",
            "part" to "snippet",
            "type" to "video",
            "videoCategoryId" to CATEGORY_MUSIC,
            "maxResults" to "15",
            "q" to query
        )
        return rank(query, parseVideos(json))
    }

    // Some results come without a video id, even though only videos are requested
    internal fun parseVideos(json: JsonObject): List<Video> =
        json.getAsJsonArray("items").orEmpty().mapNotNull {
            val item = it as? JsonObject ?: return@mapNotNull null
            val id = item.getAsJsonObject("id")?.string("videoId") ?: return@mapNotNull null
            val snippet = item.getAsJsonObject("snippet")
            Video(id, snippet?.string("title").orEmpty(), snippet?.string("channelTitle").orEmpty())
        }

    private fun JsonArray?.orEmpty(): Iterable<JsonElement> = this ?: emptyList()

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString

    /** Throws [ApiException] if Google does not accept the key. Costs 1 of 10000 daily units. */
    @Throws(IOException::class)
    fun checkKey(apiKey: String) {
        get(apiKey, "videoCategories", "part" to "id", "regionCode" to "US")
    }

    /** The request was rejected; [message] is the explanation from Google. */
    class ApiException(message: String) : IOException(message)

    private fun get(apiKey: String, method: String, vararg query: Pair<String, String>): JsonObject {
        val url = Uri.parse("https://www.googleapis.com/youtube/v3/$method").buildUpon()
            .apply { query.forEach { (name, value) -> appendQueryParameter(name, value) } }
            .build()
        val connection = URL(url.toString()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.useCaches = false // the cache is for map tiles
            connection.setRequestProperty("X-Goog-Api-Key", apiKey)
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw ApiException(errorMessage(body) ?: "HTTP $code")
            }
            return connection.inputStream.bufferedReader()
                .use { JsonParser.parseReader(it) }.asJsonObject
        } catch (e: JsonParseException) {
            throw IOException("Unexpected reply from YouTube", e)
        } catch (e: IllegalStateException) { // not a JSON object
            throw IOException("Unexpected reply from YouTube", e)
        } finally {
            connection.disconnect()
        }
    }

    // Google may add HTML links to it
    internal fun errorMessage(body: String): String? = try {
        JsonParser.parseString(body).asJsonObject.getAsJsonObject("error")
            .get("message").asString.replace(Regex("<[^>]*>"), "")
    } catch (e: RuntimeException) {
        null // not the expected JSON
    }

    /**
     * YouTube's top hit is often a lesson, karaoke or nursery version, so prefer official
     * recordings and push those down, unless the query asks for them. Ties keep YouTube's order.
     */
    internal fun rank(query: String, videos: List<Video>): List<Video> {
        val unwanted = UNWANTED.filterNot { it.containsMatchIn(query) }
        return videos.withIndex().sortedByDescending { (index, video) ->
            var score = -0.2 * index
            if (video.channel.endsWith("VEVO")) score += 3
            if (OFFICIAL.containsMatchIn(video.title)) score += 2
            // "<Artist> - Topic" channels hold the label's own audio, but also obscure covers:
            // trust them only when the artist shows up in the query or in another result.
            if (video.channel.endsWith(TOPIC)) {
                val artist = video.channel.removeSuffix(TOPIC)
                val known = query.contains(artist, true) ||
                        videos.any { it !== video && it.title.contains(artist, true) }
                if (known) score += 3
            }
            score - 4 * unwanted.count { it.containsMatchIn(video.title + " " + video.channel) }
        }.map { it.value }
    }

    private const val TOPIC = " - Topic"
    private val OFFICIAL = Regex("\\bofficial\\b", RegexOption.IGNORE_CASE)
    private val UNWANTED = listOf(
        "karaoke", "tutorial|lesson|how to play|chords", "cover|tribute",
        "kids|nursery|toddlers?|cartoon|baby", "live", "reaction|reacts"
    ).map { Regex("\\b($it)\\b", RegexOption.IGNORE_CASE) }
}
