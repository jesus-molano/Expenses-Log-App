package dev.jesusmolano.expenselog.core.util

import java.text.Normalizer
import java.util.Locale

object TextFold {
    private val diacritics = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    fun fold(value: String): String =
        diacritics
            .replace(Normalizer.normalize(value, Normalizer.Form.NFD), "")
            .lowercase(Locale.ROOT)
            .trim()

    fun hasWord(
        foldedText: String,
        phrase: String,
    ): Boolean {
        val escaped = Regex.escape(phrase)
        return Regex("(^|[^\\p{L}\\p{N}])$escaped($|[^\\p{L}\\p{N}])").containsMatchIn(foldedText)
    }

    fun wordsOf(folded: String): List<String> = folded.split(nonWord).filter { it.isNotEmpty() }
}
