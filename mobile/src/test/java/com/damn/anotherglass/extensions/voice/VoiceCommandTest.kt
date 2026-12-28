package com.damn.anotherglass.extensions.voice

import com.damn.anotherglass.extensions.voice.VoiceCommand.Call
import com.damn.anotherglass.extensions.voice.VoiceCommand.CancelTimer
import com.damn.anotherglass.extensions.voice.VoiceCommand.Media
import com.damn.anotherglass.extensions.voice.VoiceCommand.Navigate
import com.damn.anotherglass.extensions.voice.VoiceCommand.PickTimer
import com.damn.anotherglass.extensions.voice.VoiceCommand.PlaySong
import com.damn.anotherglass.extensions.voice.VoiceCommand.SendText
import com.damn.anotherglass.extensions.voice.VoiceCommand.ShowAgenda
import com.damn.anotherglass.extensions.voice.VoiceCommand.ShowContacts
import com.damn.anotherglass.extensions.voice.VoiceCommand.StartTimer
import com.damn.anotherglass.extensions.voice.VoiceCommand.StopNavigation
import com.damn.anotherglass.extensions.voice.VoiceCommand.TalkToAssistant
import com.damn.anotherglass.shared.media.MediaCommandData.Command
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandTest {

    private fun check(expected: VoiceCommand?, vararg phrases: String?) =
        phrases.forEach { assertEquals(it, expected, VoiceCommand.parse(it)) }

    @Test
    fun media() {
        check(Media(Command.Play), "play", "Play music", "resume", "resume the music")
        check(Media(Command.Pause), "pause", "stop", "stop the music", "pause this song")
        check(Media(Command.Next), "next", "skip this song", "next track please")
        check(Media(Command.Previous), "previous song", "go back", "back")
    }

    @Test
    fun songs() {
        check(PlaySong("Wagon Wheel"), "play Wagon Wheel", "Play the song Wagon Wheel", "put on Wagon Wheel")
        check(PlaySong("Next to Me"), "play Next to Me")
    }

    @Test
    fun navigation() {
        check(Navigate("Sonic"), "navigate to Sonic", "Take me to Sonic", "Sonic")
        check(Navigate("home"), "take me home", "navigate home")
        // start with a media word, but are places
        check(Navigate("Nextdoor Cafe"), "Nextdoor Cafe", "go to Nextdoor Cafe")
        check(Navigate("Back Bay"), "Back Bay")
        check(Navigate("Skippers Diner"), "Skippers Diner")
    }

    @Test
    fun stopNavigationIsNotADestination() =
        check(StopNavigation, "stop navigation", "Cancel the route", "end navigation")

    @Test
    fun assistant() {
        check(
            TalkToAssistant, "talk to assistant", "Talk to the assistant", "talk to my Google Assistant",
            "Talk to Gemini", "ask Gemini", "ask Gemini what the weather is", "Hey Google", "ask Google",
            "assistant", "Gemini", "open Gemini"
        )
        // not the assistant
        check(Navigate("Google"), "navigate to Google")
        check(Navigate("Gemini Theater"), "take me to Gemini Theater", "Gemini Theater")
        check(PlaySong("Gemini"), "play Gemini")
    }

    @Test
    fun timer() {
        val minute = 60_000L
        check(StartTimer(5 * minute), "set a timer for 5 minutes", "timer 5 min", "Start a five minute timer", "5-minute timer")
        check(StartTimer(90 * minute), "set a timer for an hour and a half", "timer for 1 hour and 30 minutes", "one and a half hour timer")
        check(StartTimer(30 * minute), "set a timer for half an hour", "set a timer for thirty minutes")
        check(StartTimer(minute * 5 / 2), "set a timer for two and a half minutes")
        check(StartTimer(85 * minute), "set a timer for an hour and twenty five minutes")
        check(StartTimer(45_000), "45 second timer", "set a timer for forty five seconds")
        check(StartTimer(minute), "set a timer for a minute")
        check(PickTimer, "set a timer", "start the timer", "timer")
        check(CancelTimer, "cancel the timer", "stop timer", "turn off my timer")
        // not a timer
        check(Navigate("the Timer Cafe"), "navigate to the Timer Cafe")
        check(PlaySong("Timer"), "play Timer")
    }

    @Test
    fun agenda() {
        check(
            ShowAgenda, "calendar", "show my calendar", "what's on my calendar", "What's on my calendar today",
            "my agenda", "what is my schedule for tomorrow", "what do I have today", "what's next"
        )
        check(Navigate("the calendar shop"), "take me to the calendar shop")
        check(Media(Command.Next), "next")
    }

    @Test
    fun calls() {
        check(Call("Mom"), "call Mom", "Call Mom", "make a call to Mom", "make a phone call to Mom", "give Mom a call", "dial Mom")
        check(Call("John Smith at work"), "call John Smith at work")
        check(Call("555 0100"), "call 555 0100")
        check(Call(""), "call", "make a call")
        // not a call
        check(Navigate("Callaway Gardens"), "Callaway Gardens")
        check(PlaySong("Call Me Maybe"), "play Call Me Maybe")
        check(Navigate("Call Center"), "navigate to Call Center")
    }

    @Test
    fun contacts() {
        check(ShowContacts, "show my contacts", "contacts", "my favorites", "favourites", "show me my starred contacts", "favorite people")
        check(PlaySong("favorites"), "play favorites")
        check(Navigate("People's Park"), "People's Park")
    }

    @Test
    fun texts() {
        check(SendText("Mom I'm running late"), "text Mom I'm running late", "send a text to Mom I'm running late", "message Mom I'm running late")
        check(SendText("Mom"), "text Mom", "send a message to Mom", "send a text message to Mom")
        check(SendText("Mom", true, "I'm running late"), "send Mom a text saying I'm running late", "send Mom a message I'm running late")
        check(SendText("John Smith", true), "send John Smith a message")
        check(SendText(""), "text", "send a message")
        check(Navigate("Texas Roadhouse"), "Texas Roadhouse")
        check(Navigate("send it"), "send it")
    }

    @Test
    fun empty() = check(null, null, "", "  ")
}
