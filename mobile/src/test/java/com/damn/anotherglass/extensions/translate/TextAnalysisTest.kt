package com.damn.anotherglass.extensions.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAnalysisTest {

    private fun block(vararg lines: String, confidence: Float = 0.9f) =
        FoundBlock(lines.map { FoundLine(it, confidence) }, 0f, 0f, 1f, 1f)

    private fun best(vararg found: Pair<Script, FoundBlock>) =
        TextAnalysis.bestScript(found.associate { it.first to listOf(it.second) })

    @Test
    fun `finds the script`() {
        assertEquals(Script.Latin, best(Script.Latin to block("Sortie de secours"), Script.Chinese to block("Sortie de secours")))
        assertEquals(Script.Japanese, best(
            Script.Latin to block("H 0", confidence = 0.3f),
            Script.Chinese to block("非常口 出口"),
            Script.Japanese to block("非常口はこちら")
        ))
        assertEquals(Script.Korean, best(Script.Latin to block("Exit"), Script.Korean to block("비상구 Exit")))
        assertEquals(Script.Devanagari, best(Script.Devanagari to block("निकास द्वार")))
    }

    @Test
    fun `Chinese is not taken for Japanese`() {
        assertEquals(Script.Chinese, best(
            Script.Chinese to block("请勿吸烟"), Script.Japanese to block("请勿吸烟")
        ))
        assertEquals(0, TextAnalysis.nativeLetters(Script.Japanese, "请勿在此处吸烟谢谢合作の"))
    }

    @Test
    fun `a single wrong letter does not change the script`() {
        assertEquals(Script.Latin, best(
            Script.Latin to block("Bienvenue au restaurant"), Script.Chinese to block("Bienvenue au restaurant 口")
        ))
    }

    @Test
    fun `nothing to read`() {
        assertNull(best())
        assertNull(best(Script.Latin to block("12.50")))
        assertFalse(TextAnalysis.isReadable(block("12,50 €"), Script.Latin))
        assertFalse(TextAnalysis.isReadable(block("Ausgang", confidence = 0.2f), Script.Latin))
        assertFalse(TextAnalysis.isReadable(block("|l"), Script.Latin))
        assertTrue(TextAnalysis.isReadable(block("Ausgang"), Script.Latin))
        assertTrue(TextAnalysis.isReadable(block("出"), Script.Chinese))
    }

    @Test
    fun `knows when the others are not needed`() {
        assertTrue(TextAnalysis.isClear(Script.Latin, listOf(block("Ausgang"), block("|l", confidence = 0.2f))))
        assertFalse(TextAnalysis.isClear(Script.Latin, listOf(block("Aus gan", confidence = 0.5f))))
        assertFalse(TextAnalysis.isClear(Script.Latin, listOf(block("12,50"))))
        assertFalse(TextAnalysis.isClear(Script.Latin, emptyList()))
        assertFalse(TextAnalysis.isClear(Script.Japanese, listOf(block("Exit"))))
        assertTrue(TextAnalysis.isClear(Script.Japanese, listOf(block("非常口はこちら"))))
    }

    @Test
    fun `joins the lines of a paragraph`() {
        assertEquals("Ne pas déranger", TextAnalysis.join(listOf("Ne pas ", " déranger"), Script.Latin))
        assertEquals("Eintritt verboten", TextAnalysis.join(listOf("Ein-", "tritt verboten"), Script.Latin))
        assertEquals("Nord- Süd", TextAnalysis.join(listOf("Nord-", "Süd"), Script.Latin))
        assertEquals("立入禁止です", TextAnalysis.join(listOf("立入禁止", "です"), Script.Japanese))
        assertEquals("비상 구", TextAnalysis.join(listOf("비상", "", "구"), Script.Korean))
    }

    @Test
    fun `capital letters`() {
        assertTrue(TextAnalysis.isAllCaps("SORTIE DE SECOURS 2"))
        assertFalse(TextAnalysis.isAllCaps("Sortie"))
        assertFalse(TextAnalysis.isAllCaps("非常口"))
        assertEquals("Sortie de secours", TextAnalysis.fromCaps("SORTIE DE SECOURS", "fr"))
        assertEquals("¡Salida", TextAnalysis.fromCaps("¡SALIDA", "es"))
        assertEquals("Çıkış", TextAnalysis.fromCaps("ÇIKIŞ", "tr"))
    }

    @Test
    fun `one picture is not enough to be sure of the language`() {
        val vote = LanguageVote()
        assertNull(vote.winner)
        vote.add(mapOf("it" to 0.5f, "es" to 0.4f))
        assertEquals("it", vote.winner)
        vote.add(mapOf("es" to 0.9f))
        assertEquals("es", vote.winner)
        assertFalse(vote.isSure)
        vote.add(mapOf("es" to 0.9f))
        assertTrue(vote.isSure)
        vote.clear()
        assertFalse(vote.isSure)
    }

    @Test
    fun `another text can be in another language`() {
        val vote = LanguageVote()
        repeat(5) { vote.add(mapOf("fr" to 0.99f)) }
        vote.add(mapOf("es" to 0.3f, "fr" to 0.2f)) // it can be anything
        assertEquals("fr", vote.winner)
        vote.add(mapOf("es" to 0.95f))
        assertEquals("es", vote.winner)
        assertFalse(vote.isSure)
        vote.add(mapOf("es" to 0.95f))
        assertTrue(vote.isSure)
    }
}
