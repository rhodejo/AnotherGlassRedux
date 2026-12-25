package com.damn.anotherglass.extensions.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerFinderTest {

    private fun screen(vararg texts: String) = texts.map { ScreenText(it) }

    @Test
    fun findsWhatShowsUpAfterTheQuestion() {
        val finder = AnswerFinder()
        finder.onStarted(screen("Gemini", "Old question", "Old answer"))
        finder.onListening(screen("Gemini", "Old question", "Old answer", "ask me a"))
        finder.onListening(screen("Gemini", "Old question", "Old answer", "ask me a trivia question"))
        assertEquals("", finder.answer(screen("Gemini", "Old answer", "Ask me a trivia question.")))
        assertEquals(
            "Sure!\nWhat is the capital of Peru?",
            finder.answer(
                screen("Gemini", "Old answer", "Ask me a trivia question.", "Sure!", "What is the capital of Peru?") +
                        ScreenText("Share", isButton = true) + ScreenText("Ask Gemini", isEditable = true)
            )
        )
    }

    /** Recorded from Gemini. */
    @Test
    fun findsAnswerOfGemini() {
        val finder = AnswerFinder()
        val input = ScreenText("Ask Gemini", "EditText", isEditable = true)
        val minimize = ScreenText("Minimize", "Button", isButton = true)
        finder.onStarted(listOf(ScreenText("Share screen with Live", "TextView", isButton = true), input))
        finder.onListening(emptyList())
        assertEquals("", finder.answer(listOf(minimize, ScreenText("Just a sec\u2026", "TextView"))))
        val question = "What is the only planet in our solar system that rotates on its side?"
        val answer = finder.answer(
            listOf(
                minimize, ScreenText(question, "TextView"),
                ScreenText("Continue in app", "Button", isButton = true), input
            )
        )
        assertEquals(question, answer)
        assertTrue(AnswerFinder.isQuestion(answer))
    }

    @Test
    fun knowsWhatCanBeStatus() {
        assertTrue(AnswerFinder.canBeStatus("Searching the web"))
        assertTrue(AnswerFinder.canBeStatus("Connecting to Google Maps"))
        assertTrue(AnswerFinder.canBeStatus("Lima"))
        assertFalse(AnswerFinder.canBeStatus("It is Lima."))
        assertFalse(AnswerFinder.canBeStatus("Lima, Arequipa, Trujillo, Chiclayo and many others"))
    }

    @Test
    fun removesInvisibleCharacters() {
        assertEquals("Lima \u2022 Peru\nCusco", AnswerFinder.clean("\u200bLima  \u2022 Peru\n\u200bCusco "))
    }

    @Test
    fun recognizesCorrectedQuestion() {
        assertTrue(AnswerFinder.isSame("play music by the beetles", "play music by the beatles"))
        assertFalse(AnswerFinder.isSame("what is the capital of peru", "the capital of peru is lima"))
        assertFalse(AnswerFinder.isSame("tell me a joke", "why did the chicken cross the road"))
    }

    @Test
    fun knowsWhenAReplyIsExpected() {
        assertTrue(AnswerFinder.isQuestion("Lima. Want another one?"))
        assertTrue(AnswerFinder.isQuestion("Want another one? \uD83D\uDE00"))
        assertTrue(AnswerFinder.isQuestion("Did you mean \"Lima?\""))
        assertFalse(AnswerFinder.isQuestion("Did you know? It is Lima."))
        assertFalse(AnswerFinder.isQuestion(""))
    }
}
