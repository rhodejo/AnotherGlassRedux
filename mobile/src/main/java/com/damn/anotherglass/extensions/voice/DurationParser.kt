package com.damn.anotherglass.extensions.voice

/** Understands "5 minutes", "an hour and a half", "one hour and twenty five minutes". */
internal object DurationParser {

    private const val SECOND = 1000L
    private const val MINUTE = 60 * SECOND
    private const val HOUR = 60 * MINUTE

    private val UNITS = mapOf(
        "second" to SECOND, "seconds" to SECOND, "sec" to SECOND, "secs" to SECOND,
        "minute" to MINUTE, "minutes" to MINUTE, "min" to MINUTE, "mins" to MINUTE,
        "hour" to HOUR, "hours" to HOUR, "hr" to HOUR, "hrs" to HOUR
    )
    private val NUMBERS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
        "nineteen"
    ).withIndex().associate { (value, word) -> word to value.toDouble() } + mapOf(
        "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0, "fifty" to 50.0,
        "sixty" to 60.0, "ninety" to 90.0
    )

    /** In milliseconds, null if there is none in the text. */
    fun parse(text: String): Long? {
        val words = text.lowercase().split(Regex("[^a-z0-9.]+")).map { it.trim('.') }.filter { it.isNotEmpty() }
        var total = 0.0
        var number: Double? = null
        var isArticle = false // "a" is a number only in front of a unit
        var lastUnit = 0L
        for ((index, word) in words.withIndex()) {
            val unit = UNITS[word]
            val value = word.toDoubleOrNull() ?: NUMBERS[word]
            when {
                unit != null -> {
                    total += (number ?: continue) * unit
                    lastUnit = unit
                    number = null
                }
                value != null -> {
                    val tens = number
                    number = if (tens != null && tens >= 20 && tens % 10 == 0.0 && value < 10) tens + value else value
                    isArticle = false
                }
                word == "a" || word == "an" -> if (number == null) {
                    number = 1.0
                    isArticle = true
                }
                word == "half" -> {
                    val hasUnit = words.drop(index + 1).take(2).any { it in UNITS }
                    if (hasUnit) number = if (number == null || isArticle) 0.5 else number + 0.5
                    else { // "an hour and a half"
                        total += lastUnit / 2
                        number = null
                    }
                    isArticle = false
                }
                word == "and" -> Unit
                else -> number = null // "a timer"
            }
        }
        return total.toLong().takeIf { it >= SECOND }
    }
}
