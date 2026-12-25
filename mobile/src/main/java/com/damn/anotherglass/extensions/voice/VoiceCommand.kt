package com.damn.anotherglass.extensions.voice

import com.damn.anotherglass.shared.media.MediaCommandData.Command

/** What a phrase spoken to Glass asks for. */
sealed interface VoiceCommand {
    data class PlaySong(val query: String) : VoiceCommand
    data class Media(val command: Command) : VoiceCommand
    data class Navigate(val destination: String) : VoiceCommand
    data object StopNavigation : VoiceCommand
    data object TalkToAssistant : VoiceCommand
    data class StartTimer(val durationMs: Long) : VoiceCommand
    data object CancelTimer : VoiceCommand
    /** Without saying how long */
    data object PickTimer : VoiceCommand
    data object ShowAgenda : VoiceCommand

    companion object {
        private val PLAY_PREFIXES = listOf(
            "play the song ", "play song ", "play the album ", "play album ", "play some ",
            "play ", "put on "
        )
        private val NAVIGATE_PREFIXES = listOf(
            "navigate me to ", "navigate to ", "navigate ", "directions to ", "directions ",
            "take me to ", "take me ", "drive me to ", "drive to ", "go to "
        )
        private val MEDIA = mapOf(
            "play" to Command.Play, "resume" to Command.Play, "unpause" to Command.Play,
            "pause" to Command.Pause, "stop" to Command.Pause,
            "next" to Command.Next, "skip" to Command.Next,
            "previous" to Command.Previous, "back" to Command.Previous, "go back" to Command.Previous
        )
        private val MEDIA_FILLERS =
            setOf("the", "this", "that", "my", "music", "song", "track", "playback", "playing", "please", "one")
        private val STOP_NAVIGATION =
            Regex("(stop|cancel|end|exit|quit) (the )?(navigation|navigating|directions|route)")

        // It can't be given a question, so anything after the name has to be said again
        private val ASSISTANT = Regex(
            "((talk|speak) (to|with) |ask |open |start |launch |hey |ok |okay )(the |my )?" +
                    "((google |voice )?assistant|(google )?gemini)( .*)?"
        )
        private val ASSISTANT_NAMES = setOf("assistant", "google assistant", "gemini", "google gemini")
        private val GOOGLE = Regex("((talk|speak) (to|with) |ask |hey |ok |okay )google( .*)?")

        private val TIMER = Regex("\\btimers?\\b")
        private val CANCEL_TIMER = Regex("(stop|cancel|end|clear|delete|remove|turn off) .*\\btimers?\\b.*")
        private const val MAX_TIMER_MS = 24 * 60 * 60 * 1000L

        private val AGENDA = Regex(
            ".*\\b(calendar|agenda|schedule)\\b.*|what('s| is) next|" +
                    "(what('s| is) (planned|happening|on)( for)?|what do i have( planned| going on)?( for)?) " +
                    "(today|tomorrow|this week|next)"
        )

        /** Returns null for an empty phrase. Anything unknown is taken as a place to go to. */
        fun parse(phrase: String?): VoiceCommand? {
            val text = phrase?.trim().orEmpty()
            if (text.isEmpty()) return null
            val lower = text.lowercase()

            if (STOP_NAVIGATION.matches(lower)) return StopNavigation
            if (lower in ASSISTANT_NAMES || ASSISTANT.matches(lower) || GOOGLE.matches(lower))
                return TalkToAssistant
            // before songs, "play music" and "play the song" just resume
            media(lower)?.let { return Media(it) }
            // "play the timer song" and "navigate to the calendar shop" are something else
            if ((PLAY_PREFIXES + NAVIGATE_PREFIXES).none { lower.startsWith(it) }) {
                if (TIMER.containsMatchIn(lower)) return timer(lower)
                if (AGENDA.matches(lower)) return ShowAgenda
            }
            after(PLAY_PREFIXES, lower, text)?.let { return PlaySong(it) }
            return Navigate(after(NAVIGATE_PREFIXES, lower, text) ?: text)
        }

        private fun timer(lower: String): VoiceCommand =
            if (CANCEL_TIMER.matches(lower)) CancelTimer
            else DurationParser.parse(lower)?.let { StartTimer(it.coerceAtMost(MAX_TIMER_MS)) } ?: PickTimer

        // whole words only, "Nextdoor Cafe" is not "next"
        private fun media(lower: String): Command? = MEDIA.entries.firstOrNull { (verb, _) ->
            lower == verb || lower.startsWith("$verb ") &&
                    lower.removePrefix("$verb ").split(' ').all { it in MEDIA_FILLERS }
        }?.value

        private fun after(prefixes: List<String>, lower: String, text: String): String? =
            prefixes.firstOrNull { lower.startsWith(it) }
                ?.let { text.substring(it.length).trim() }
                ?.takeIf { it.isNotEmpty() }
    }
}
