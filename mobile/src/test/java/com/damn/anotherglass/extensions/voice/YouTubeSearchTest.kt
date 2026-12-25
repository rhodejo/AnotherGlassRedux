package com.damn.anotherglass.extensions.voice

import com.damn.anotherglass.extensions.voice.YouTubeSearch.Video
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

/** Titles and order are taken from real API responses. */
class YouTubeSearchTest {

    private fun best(query: String, vararg videos: Pair<String, String>) =
        YouTubeSearch.rank(query, videos.map { Video(it.first, it.first, it.second) }).first()

    @Test
    fun prefersOfficialRecordingOverNurseryRhyme() = assertEquals(
        "FrankSinatraVEVO", best(
            "Jingle Bells",
            "Jingle Bells Christmas Song | Animated Nursery Rhyme | Kids Channel" to "Kids Channel Nursery Rhymes and Baby Songs",
            "Bobby Helms - Jingle Bell Rock (Lyrics)" to "LyricLandia",
            "Frank Sinatra - Jingle Bells (Official Music Video)" to "FrankSinatraVEVO",
            "Jingle Bells" to "Super Simple Songs - Topic",
        ).channel
    )

    @Test
    fun ignoresLessonsAndUnknownCovers() = assertEquals(
        "BUGG Lyrics", best(
            "Friends in Low Places",
            "How To Play \"Friends in Low Places\" on Guitar - Garth Brooks" to "Marty Music",
            "Garth Brooks - Friends in Low Places (Lyrics) | BUGG Lyrics" to "BUGG Lyrics",
            "Friends In Low Places" to "Worthikids - Topic",
            "Friends in Low Places" to "Garth Brooks Tribute - Topic",
        ).channel
    )

    @Test
    fun honoursAnExplicitKaraokeRequest() = assertEquals(
        "Sing King", best(
            "Wagon Wheel karaoke",
            "Darius Rucker - Wagon Wheel (Karaoke Version)" to "Sing King",
            "Wagon Wheel" to "Lou Reed - Topic",
        ).channel
    )

    @Test
    fun keepsYouTubeOrderWhenNothingStandsOut() = assertEquals(
        "Magic Club", best(
            "Christmas music",
            "Top Christmas Songs of All Time" to "Magic Club",
            "Old Christmas" to "Peaceful Melodies",
        ).channel
    )

    @Test
    fun readsTheReasonFromGoogleErrors() {
        assertEquals(
            "The request cannot be completed because you have exceeded your quota.",
            YouTubeSearch.errorMessage(
                """{"error":{"code":403,"message":"The request cannot be completed because you have exceeded your <a href=\"/youtube/v3/getting-started#quota\">quota</a>."}}"""
            )
        )
        assertEquals(null, YouTubeSearch.errorMessage("<html>Bad gateway</html>"))
    }

    @Test
    fun skipsResultsWithoutVideoId() {
        val json = JsonParser.parseString(
            """{"items":[
                {"id":{"kind":"youtube#channel","channelId":"c"},"snippet":{"title":"A channel","channelTitle":"A"}},
                {"id":{"kind":"youtube#video"},"snippet":{"title":"No id","channelTitle":"B"}},
                {"snippet":{"title":"No id at all"}},
                {"id":{"videoId":"v1"}},
                {"id":{"videoId":"v2"},"snippet":{"title":"Song","channelTitle":"Artist"}}
            ]}"""
        ).asJsonObject
        assertEquals(listOf(Video("v1", "", ""), Video("v2", "Song", "Artist")), YouTubeSearch.parseVideos(json))
        assertEquals(emptyList<Video>(), YouTubeSearch.parseVideos(JsonParser.parseString("{}").asJsonObject))
    }
}
