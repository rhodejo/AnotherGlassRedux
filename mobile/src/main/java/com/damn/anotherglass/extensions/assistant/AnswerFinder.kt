package com.damn.anotherglass.extensions.assistant

/**
 * Tells the answer of the assistant from everything else on its screen. Nothing marks it, but it
 * only shows up after the wearer has asked: whatever was there before is not the answer.
 */
internal class AnswerFinder {

    private val known = HashSet<String>()
    private val initial = HashSet<String>()
    private var heard = emptyList<String>()

    /** What is there when the assistant starts to listen. */
    fun onStarted(screen: List<ScreenText>) {
        known.clear()
        screen.mapTo(known) { normalize(it.text) }
        initial.clear()
        initial.addAll(known)
        heard = emptyList()
    }

    /** While it listens: anything new is what it hears. */
    fun onListening(screen: List<ScreenText>) {
        val texts = screen.map { normalize(it.text) }
        known.addAll(texts)
        val new = texts.filter { it !in initial && it.length >= MIN_HEARD }
        if (new.isNotEmpty()) heard = new
    }

    fun answer(screen: List<ScreenText>): String = screen
        .filter { !it.isButton && !it.isEditable && !isPlaceholder(it.text) }
        .filter {
            val text = normalize(it.text)
            text.isNotEmpty() && text !in known && heard.none { question -> isSame(question, text) }
        }
        .map { clean(it.text) }
        .filter { it.isNotEmpty() }
        .distinct() // some are there twice, for screen readers
        .joinToString("\n")

    companion object {
        private const val MIN_HEARD = 3
        private const val MAX_CHANGE = 0.3
        private const val MAX_PLACEHOLDER = 30
        private const val MAX_STATUS = 40

        /** "Just a sec…", it is replaced by the answer. */
        internal fun isPlaceholder(text: String): Boolean =
            text.length <= MAX_PLACEHOLDER && (text.trimEnd().endsWith('\u2026') || text.trimEnd().endsWith("..."))

        /** "Searching the web" looks like this, but so does "Lima": it is an answer if it is spoken. */
        fun canBeStatus(answer: String): Boolean =
            answer.length <= MAX_STATUS && answer.lastOrNull()?.let { it !in END } ?: true

        /** Links are surrounded by invisible characters. */
        internal fun clean(text: String): String = text
            .filter { it != '\u200b' && it != '\u200c' && it != '\u2060' && it != '\ufeff' }
            .replace(Regex("[ \\t\u00a0]+"), " ").trim()

        /** Emoji and formatting can follow the question mark. */
        fun isQuestion(answer: String): Boolean =
            answer.trimEnd { !it.isLetterOrDigit() && it !in END }.trimEnd('"', '\u201d', ')').endsWith('?')

        private const val END = ".!?\"\u201d)"

        internal fun normalize(text: String): String =
            text.lowercase().filter { it.isLetterOrDigit() || it.isWhitespace() }
                .trim().replace(Regex("\\s+"), " ")

        /** The assistant corrects what it has heard once the wearer stops speaking. */
        internal fun isSame(question: String, text: String): Boolean {
            if (question == text) return true
            val words = question.split(' ')
            val others = text.split(' ')
            return changes(words, others) <= MAX_CHANGE * maxOf(words.size, others.size)
        }

        /** How many words have to be added, removed or replaced (Levenshtein distance). */
        private fun changes(from: List<String>, to: List<String>): Int {
            var row = IntArray(to.size + 1) { it }
            for (i in 1..from.size) {
                val next = IntArray(to.size + 1)
                next[0] = i
                for (j in 1..to.size) next[j] = minOf(
                    row[j] + 1, next[j - 1] + 1, row[j - 1] + if (from[i - 1] == to[j - 1]) 0 else 1
                )
                row = next
            }
            return row[to.size]
        }
    }
}
