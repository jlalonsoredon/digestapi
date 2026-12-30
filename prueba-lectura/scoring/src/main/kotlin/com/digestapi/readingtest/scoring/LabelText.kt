package com.digestapi.readingtest.scoring

import java.text.Normalizer

private val LINE_HYPHEN = Regex("-[ \\t]*\\r?\\n\\s*")
private val TRACES = Regex("pueden?\\s+contener", RegexOption.IGNORE_CASE)
private val ACCENTS = Regex("\\p{M}+")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

internal const val SIGNS = ",;:.()[]"

/** Une las palabras partidas y las tildes escritas como carácter aparte. */
internal fun clean(text: String): String =
    Normalizer.normalize(text.replace(LINE_HYPHEN, ""), Normalizer.Form.NFC)

/** Separa los ingredientes de la frase de trazas. */
internal fun splitPlaces(text: String): Map<Place, String> {
    val start = TRACES.find(text)?.range?.first ?: text.length
    return mapOf(Place.INGREDIENTS to text.take(start), Place.TRACES to text.drop(start))
}

/** Palabras en minúsculas y sin tildes, separadas y rodeadas por un espacio. */
internal fun plainWords(text: String): String =
    " " + Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()
        .replace(NOT_WORD, " ").trim() + " "

internal fun String.isDecimalSeparator(index: Int): Boolean =
    this[index] in ",." && getOrNull(index - 1)?.isDigit() == true && getOrNull(index + 1)?.isDigit() == true

/** La «y» suelta separa igual que una coma. */
internal fun String.isLoneY(index: Int): Boolean =
    this[index] in "yY" && getOrNull(index - 1)?.isLetterOrDigit() != true && getOrNull(index + 1)?.isLetterOrDigit() != true

/** Signos y «y» que separan ingredientes, en orden y sin el punto final. */
internal fun separators(text: String): List<Char> {
    val body = text.trim().removeSuffix(".")
    return body.indices.mapNotNull { index ->
        when {
            body.isLoneY(index) -> 'y'
            body[index] in SIGNS && !body.isDecimalSeparator(index) -> body[index]
            else -> null
        }
    }
}
