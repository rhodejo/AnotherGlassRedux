package com.damn.anotherglass.extensions.translate

import com.google.mlkit.nl.translate.TranslateLanguage
import java.text.Collator
import java.util.Locale

/** The languages of the translator, as codes such as "fr". */
object Languages {

    const val ENGLISH = TranslateLanguage.ENGLISH

    /** The translator knows more languages than the phone can read. */
    private val unreadable = setOf(
        TranslateLanguage.ARABIC, TranslateLanguage.BELARUSIAN, TranslateLanguage.BENGALI,
        TranslateLanguage.BULGARIAN, TranslateLanguage.GEORGIAN, TranslateLanguage.GREEK,
        TranslateLanguage.GUJARATI, TranslateLanguage.HEBREW, TranslateLanguage.KANNADA,
        TranslateLanguage.MACEDONIAN, TranslateLanguage.PERSIAN, TranslateLanguage.RUSSIAN,
        TranslateLanguage.TAMIL, TranslateLanguage.TELUGU, TranslateLanguage.THAI,
        TranslateLanguage.UKRAINIAN, TranslateLanguage.URDU
    )

    val all: List<String> by lazy { sort(TranslateLanguage.getAllLanguages()) }
    val readable: List<String> by lazy { sort(all.filter { it !in unreadable }) }

    fun name(language: String): String =
        Locale.forLanguageTag(language).getDisplayLanguage(Locale.getDefault())
            .replaceFirstChar { it.uppercase(Locale.getDefault()) }

    private fun sort(languages: Collection<String>): List<String> {
        val collator = Collator.getInstance()
        return languages.sortedWith { a, b -> collator.compare(name(a), name(b)) }
    }

    fun script(language: String): Script = when (language) {
        TranslateLanguage.CHINESE -> Script.Chinese
        TranslateLanguage.JAPANESE -> Script.Japanese
        TranslateLanguage.KOREAN -> Script.Korean
        TranslateLanguage.HINDI, TranslateLanguage.MARATHI -> Script.Devanagari
        else -> Script.Latin
    }

    /** From the code of the language detector. null if it can't be translated, or not read. */
    fun fromDetected(code: String): String? = when (code) {
        "fil" -> TranslateLanguage.TAGALOG
        "nb", "nn" -> TranslateLanguage.NORWEGIAN
        else -> code
    }.takeIf { it in readable }

    /** The one of the phone, if the translator knows it. */
    fun ofPhone(): String = TranslateLanguage.fromLanguageTag(Locale.getDefault().language) ?: ENGLISH
}
