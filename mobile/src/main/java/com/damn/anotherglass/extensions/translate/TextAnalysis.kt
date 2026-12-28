package com.damn.anotherglass.extensions.translate

import java.util.Locale

/** There is a separate recognizer for each. All of them can read Latin letters too. */
enum class Script { Latin, Chinese, Japanese, Korean, Devanagari }

internal data class FoundLine(val text: String, val confidence: Float)

/** A paragraph in the picture. Its place is in parts of the picture, from 0 to 1. */
internal data class FoundBlock(
    val lines: List<FoundLine>,
    val left: Float, val top: Float, val right: Float, val bottom: Float
)

/** What can be said about a text without a model. */
internal object TextAnalysis {

    private const val MIN_CONFIDENCE = 0.4f
    private const val CLEAR_CONFIDENCE = 0.6f
    /** Of the letters in a text, others are taken for mistakes of the recognizer */
    private const val MIN_NATIVE_SHARE = 0.2f
    private const val MIN_KANA_SHARE = 0.1f
    private const val MIN_NATIVE_LETTERS = 2

    fun nativeLetters(script: Script, text: String): Int = when (script) {
        Script.Latin -> count(text) { it == Character.UnicodeScript.LATIN }
        Script.Chinese -> count(text) { it == Character.UnicodeScript.HAN }
        Script.Korean -> count(text) { it == Character.UnicodeScript.HANGUL }
        Script.Devanagari -> count(text) { it == Character.UnicodeScript.DEVANAGARI }
        Script.Japanese -> {
            val kana = count(text) {
                it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA
            }
            val all = kana + count(text) { it == Character.UnicodeScript.HAN }
            // without any kana it is Chinese
            if (kana == 0 || kana < all * MIN_KANA_SHARE) 0 else all
        }
    }

    private inline fun count(text: String, matches: (Character.UnicodeScript) -> Boolean): Int {
        var count = 0
        var i = 0
        while (i < text.length) {
            val c = text.codePointAt(i)
            if (Character.isLetter(c) && matches(Character.UnicodeScript.of(c))) count++
            i += Character.charCount(c)
        }
        return count
    }

    /**
     * Which recognizer has understood the picture, null if there is nothing to read. A sign in
     * another script often has some Latin letters on it, so these only win if they are the most of it.
     */
    fun bestScript(found: Map<Script, List<FoundBlock>>): Script? {
        val scores = found.mapValues { (script, blocks) -> score(script, blocks) }
        val latin = scores[Script.Latin] ?: 0f
        val other = scores.filterKeys { it != Script.Latin }.maxByOrNull { it.value }
        return when {
            other != null && other.value >= MIN_NATIVE_LETTERS * MIN_CONFIDENCE
                    && other.value >= latin * MIN_NATIVE_SHARE -> other.key
            latin > 0 -> Script.Latin
            else -> null
        }
    }

    private fun score(script: Script, blocks: List<FoundBlock>): Float {
        // as a whole: a single line of Japanese can have no kana
        val lines = blocks.flatMap { it.lines }
        val native = nativeLetters(script, lines.joinToString("") { it.text })
        if (native == 0) return 0f
        val length = lines.sumOf { it.text.length }.coerceAtLeast(1)
        val confidence = lines.sumOf { (it.confidence * it.text.length).toDouble() } / length
        return (native * confidence).toFloat()
    }

    /** This recognizer has understood the picture well, so the others are not needed. */
    fun isClear(script: Script, blocks: List<FoundBlock>): Boolean {
        val readable = blocks.filter { isReadable(it, script) }
        val lines = readable.flatMap { it.lines }
        return lines.isNotEmpty() && lines.map { it.confidence }.average() >= CLEAR_CONFIDENCE
                && bestScript(mapOf(script to readable)) == script
    }

    /** Leaves out numbers, prices, and noise that only looks like letters. */
    fun isReadable(block: FoundBlock, script: Script): Boolean {
        val confidence = block.lines.map { it.confidence }.average()
        val text = block.lines.joinToString("") { it.text }
        val letters = text.count { it.isLetter() }
        val enough = if (script == Script.Latin) 3 else 1
        return confidence >= MIN_CONFIDENCE && letters >= enough && letters * 3 >= text.count { !it.isWhitespace() }
    }

    /** The lines of a paragraph as one text, a translation of single lines makes no sense. */
    fun join(lines: List<String>, script: Script): String {
        val result = StringBuilder()
        for (line in lines.map { it.trim() }.filter { it.isNotEmpty() }) {
            when {
                result.isEmpty() -> Unit
                // these don't have spaces between words
                script == Script.Chinese || script == Script.Japanese ->
                    if (isLatin(result.last()) && isLatin(line.first())) result.append(' ')
                // a word that is divided between lines
                result.length > 1 && result.last() == '-' && result[result.length - 2].isLowerCase()
                        && line.first().isLowerCase() -> result.setLength(result.length - 1)
                else -> result.append(' ')
            }
            result.append(line)
        }
        return result.toString()
    }

    private fun isLatin(c: Char) = c.isDigit() ||
            c.isLetter() && Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN

    /** Signs often are, and the translator takes such words for names and leaves them as they are. */
    fun isAllCaps(text: String) = text.count { it.isUpperCase() } >= 3 && text.none { it.isLowerCase() }

    fun fromCaps(text: String, language: String): String {
        val locale = Locale.forLanguageTag(language)
        // German nouns are capitalized, but it is not known which words are nouns
        val lower = text.lowercase(locale)
        val first = lower.indexOfFirst { it.isLetter() }
        return if (first < 0) lower
        else lower.substring(0, first) + lower.substring(first, first + 1).uppercase(locale) + lower.substring(first + 1)
    }
}

/**
 * Collects what the language of the text could be over several pictures. There are only a few
 * words in one, and a wrong guess would download the wrong language.
 */
internal class LanguageVote {
    private val votes = HashMap<String, Float>()

    fun add(guesses: Map<String, Float>) {
        // the wearer looks at something else now, the last text doesn't matter
        guesses.maxByOrNull { it.value }?.takeIf { it.value >= CERTAIN }?.let { best ->
            votes.keys.retainAll { it == best.key }
        }
        votes.entries.forEach { it.setValue(it.value * DECAY) }
        guesses.forEach { (language, confidence) ->
            votes[language] = (votes[language] ?: 0f) + confidence
        }
        votes.values.removeAll { it < FORGET }
    }

    val winner: String? get() = votes.maxByOrNull { it.value }?.key

    /** Enough to download it */
    val isSure: Boolean get() = (votes.values.maxOrNull() ?: 0f) >= SURE

    fun clear() = votes.clear()

    private companion object {
        const val DECAY = 0.7f
        const val FORGET = 0.05f
        const val CERTAIN = 0.8f
        const val SURE = 1.2f // needs at least two pictures
    }
}
