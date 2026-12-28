package com.damn.anotherglass.extensions.contacts

import java.text.Normalizer
import java.util.Locale

enum class PhoneType { Mobile, Home, Work, Other }

/** A phone number from the contacts. */
data class PhoneEntry(
    val contactId: Long,
    val name: String,
    val number: String,
    val type: PhoneType,
    /** As the phone calls it, "Mobile" */
    val label: String,
    val isStarred: Boolean = false,
    /** The one to use if there are several */
    val isDefault: Boolean = false,
    /** Of a small one */
    val photo: String? = null
)

/** Finds out who is meant. It was spoken, so names are often spelled differently. */
internal object ContactMatcher {

    /** Somebody to pick, the numbers can be different. */
    data class Person(val name: String, val forCall: PhoneEntry, val forText: PhoneEntry)

    /** [entries] are empty if nobody is called like that. */
    data class Recipient(val entries: List<PhoneEntry>, val message: String?)

    private const val MAX_NAME_WORDS = 4
    private const val MAX_OPTIONS = 8
    private const val MAX_STARRED = 20

    private const val SAME_NAME = 3
    private const val SAME_WORDS = 2
    private const val SAME_SOUND = 1

    private val TYPE = Regex(
        "(.+?)(?:['\u2019]s)? (?:(?:on|at) )?(?:(?:his|her|their|the) )?(mobile|cell|cell phone|cellphone|home|work|office)(?: phone| number)?",
        RegexOption.IGNORE_CASE
    )
    private val SAYING = Regex("(?:saying|that says|and say|to say|that)(?: |$)", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("\\+?[\\d (). -]*\\d")
    private const val MIN_DIGITS = 3

    /** A number that was said instead of a name, null if it isn't one. */
    fun asNumber(spoken: String): String? = spoken.trim()
        .takeIf { NUMBER.matches(it) && it.count(Char::isDigit) >= MIN_DIGITS }
        ?.filter { it.isDigit() || it == '+' }

    /** Who to call: one entry for each contact, or several of the only one if it isn't clear which. */
    fun find(spoken: String, all: List<PhoneEntry>): List<PhoneEntry> {
        val found = best(spoken, all)
        if (found.first >= SAME_WORDS) return choose(found.second, null)
        // "John at work", but somebody could be called "At Home" as well
        val typed = TYPE.matchEntire(spoken.trim())
        if (typed != null) {
            val byName = best(typed.groupValues[1], all)
            if (byName.first >= found.first && byName.second.isNotEmpty())
                return choose(byName.second, typeOf(typed.groupValues[2]))
        }
        return choose(found.second, null)
    }

    /** "Mom I'm running late" is a name with a message, the longest name wins. */
    fun split(request: String, all: List<PhoneEntry>): Recipient {
        val words = request.trim().split(' ').filter { it.isNotEmpty() }
        for (level in intArrayOf(SAME_WORDS, SAME_SOUND)) {
            for (count in minOf(MAX_NAME_WORDS, words.size) downTo 1) {
                val (score, entries) = best(words.take(count).joinToString(" "), all)
                if (score < level) continue
                val rest = words.drop(count).joinToString(" ")
                return Recipient(
                    choose(entries, PhoneType.Mobile),
                    SAYING.replaceFirst(rest, "").takeIf { SAYING.matchesAt(rest, 0) } ?: rest
                ).let { it.copy(message = it.message?.trim()?.ifEmpty { null }) }
            }
        }
        return Recipient(emptyList(), null)
    }

    /** The starred contacts that have a number. */
    fun starred(all: List<PhoneEntry>): List<Person> = all
        .groupBy { it.contactId }.values
        .filter { numbers -> numbers.any { it.isStarred } }
        .map { Person(it.first().name, chooseNumber(it, null).first(), chooseNumber(it, PhoneType.Mobile).first()) }
        .distinctBy { it.name to digits(it.forCall.number) }
        .sortedBy { it.name.lowercase(Locale.getDefault()) }
        .take(MAX_STARRED)

    /** For a text message, that can only go to a mobile phone. */
    fun findForText(spoken: String, all: List<PhoneEntry>): List<PhoneEntry> =
        choose(best(spoken, all).second, PhoneType.Mobile)

    /** The contacts that fit equally well, and how well that is. */
    private fun best(spoken: String, all: List<PhoneEntry>): Pair<Int, List<PhoneEntry>> {
        val words = words(spoken)
        if (words.isEmpty()) return 0 to emptyList()
        val scores = all.groupBy { it.name }.mapValues { score(words, words(it.key)) }
        val best = scores.values.maxOrNull() ?: 0
        if (best == 0) return 0 to emptyList()
        return best to all.filter { scores[it.name] == best }
    }

    private fun score(spoken: List<String>, name: List<String>): Int = when {
        spoken == name -> SAME_NAME
        contains(name, spoken) { a, b -> a == b } -> SAME_WORDS
        contains(name, spoken, ::soundsLike) -> SAME_SOUND
        else -> 0
    }

    /** All of the spoken words, in the same order. */
    private fun contains(name: List<String>, spoken: List<String>, isSame: (String, String) -> Boolean): Boolean {
        var i = 0
        for (word in name) if (i < spoken.size && isSame(word, spoken[i])) i++
        return i == spoken.size
    }

    /** One entry for each contact, those that are starred first. */
    private fun choose(entries: List<PhoneEntry>, type: PhoneType?): List<PhoneEntry> {
        val contacts = entries.groupBy { it.contactId }.values
        if (contacts.size == 1) return chooseNumber(contacts.first(), type)
        return contacts.map { chooseNumber(it, type).first() }
            .distinctBy { it.name to digits(it.number) } // the same person from two accounts
            .sortedWith(compareByDescending<PhoneEntry> { it.isStarred }.thenBy { it.name })
            .take(MAX_OPTIONS)
    }

    /** Several only if nothing speaks for one of them. */
    private fun chooseNumber(numbers: List<PhoneEntry>, type: PhoneType?): List<PhoneEntry> {
        val different = numbers.sortedByDescending { it.isDefault }.distinctBy { digits(it.number) }
        val ofType = different.filter { it.type == type }
        (ofType.firstOrNull { it.isDefault } ?: ofType.singleOrNull())?.let { return listOf(it) }
        if (ofType.isNotEmpty()) return ofType
        different.firstOrNull { it.isDefault }?.let { return listOf(it) }
        different.filter { it.type == PhoneType.Mobile }.singleOrNull()?.let { return listOf(it) }
        return different.take(MAX_OPTIONS)
    }

    private fun typeOf(word: String) = when (word.lowercase(Locale.ROOT)) {
        "home" -> PhoneType.Home
        "work", "office" -> PhoneType.Work
        else -> PhoneType.Mobile
    }

    /** The last ones, the same number can be with or without the country. */
    private fun digits(number: String) = number.filter(Char::isDigit).takeLast(9)

    private fun words(text: String): List<String> =
        Normalizer.normalize(text.lowercase(Locale.getDefault()), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("['\u2019]"), "")
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotEmpty() }

    /** "Jon" and "John", "Steven" and "Stephen". */
    private fun soundsLike(a: String, b: String): Boolean =
        a == b || minOf(a.length, b.length) >= 3 && sound(a) == sound(b) && distance(a, b) <= 2

    private fun sound(word: String): String {
        val simple = word
            .replace("ph", "f").replace("ck", "k").replace("gh", "")
            .replace(Regex("c(?=[eiy])"), "s")
            .replace('c', 'k').replace('q', 'k').replace('z', 's').replace('v', 'f').replace('y', 'i')
        val first = simple.firstOrNull() ?: return ""
        val key = StringBuilder().append(first)
        for (c in simple.drop(1)) if (c !in "aeiouh" && c != key.last()) key.append(c)
        return key.toString()
    }

    /** How many letters are different. */
    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length)
                next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length]
    }
}
