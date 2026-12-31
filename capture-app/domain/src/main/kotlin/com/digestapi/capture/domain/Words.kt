package com.digestapi.capture.domain

import java.text.Normalizer

private val ACCENTS = Regex("\\p{M}+")
private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")

/** Palabra del texto original, con su forma para buscar: en minúsculas y sin tildes. */
internal data class Word(val key: String, val range: IntRange)

internal fun wordsOf(text: String): List<Word> = WORD.findAll(text).map { match ->
    Word(Normalizer.normalize(match.value, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase(), match.range)
}.toList()

/** Forma con la que se comparan los nombres. */
internal fun searchKey(text: String): String = wordsOf(text).joinToString(" ") { it.key }
