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
    data object ShowContacts : VoiceCommand
    /** [who] is a name or a number, empty if it wasn't said */
    data class Call(val who: String) : VoiceCommand {
        override fun toString() = "Call" // names don't belong in the log
    }
    /**
     * [request] starts with a name, and the message can follow. Only the contacts tell where the
     * name ends, unless it [isOnlyName]: then the message is known, or has to be asked for.
     */
    data class SendText(
        val request: String, val isOnlyName: Boolean = false, val message: String? = null
    ) : VoiceCommand {
        override fun toString() = "SendText"
    }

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

        private val CALL = Regex("(?:please )?(?:(?:make a |place a )?(?:phone )?call(?: to)?|dial)(?: (.+))?", RegexOption.IGNORE_CASE)
        private val GIVE_A_CALL = Regex("give (.+) a (?:call|ring)", RegexOption.IGNORE_CASE)
        private val TEXT = Regex(
            "(?:please )?(?:(?:send|write) (?:a |an )?(?:text message|text|message|sms)(?: to)?|text|message)(?: (.+))?",
            RegexOption.IGNORE_CASE
        )
        private val SEND_SOMEBODY = Regex(
            "(?:send|write) (.+?) (?:a |an )(?:text message|text|message|sms)(?:(?: saying| that says| and say|:)? (.+))?",
            RegexOption.IGNORE_CASE
        )

        private val CONTACTS = Regex(
            "(?:show |open )?(?:me )?(?:my |the )?(?:(?:starred |favou?rite )?(?:contacts|people)|favou?rites)", RegexOption.IGNORE_CASE
        )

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
            people(text)?.let { return it }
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

        private fun people(text: String): VoiceCommand? {
            if (CONTACTS.matches(text)) return ShowContacts
            GIVE_A_CALL.matchEntire(text)?.let { return Call(it.groupValues[1].trim()) }
            CALL.matchEntire(text)?.let { return Call(it.groupValues[1].trim()) }
            TEXT.matchEntire(text)?.let { return SendText(it.groupValues[1].trim()) }
            SEND_SOMEBODY.matchEntire(text)?.let {
                return SendText(it.groupValues[1].trim(), true, it.groupValues[2].trim().ifEmpty { null })
            }
            return null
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
