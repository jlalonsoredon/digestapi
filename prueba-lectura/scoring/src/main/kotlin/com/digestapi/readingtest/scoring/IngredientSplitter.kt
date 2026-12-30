package com.digestapi.readingtest.scoring

/** Separa la lista por signos y por la «y» suelta. Una cantidad entre paréntesis se une al ingrediente anterior. */
object IngredientSplitter {
    private val QUANTITY = Regex("\\((\\s*\\d[^()\\[\\];:]*)\\)")

    fun split(text: String): List<String> {
        val joined = clean(text).replace(QUANTITY) { match ->
            if (separators(match.groupValues[1]).isEmpty()) " ${match.groupValues[1]} " else match.value
        }
        val items = StringBuilder()
        joined.indices.forEach { index ->
            val separates = joined.isLoneY(index) || joined[index] in SIGNS && !joined.isDecimalSeparator(index)
            items.append(if (separates) '\u0000' else joined[index])
        }
        return items.split('\u0000').map { it.trim().replace(Regex("\\s+"), " ") }.filter { item -> item.any { it.isLetterOrDigit() } }
    }
}
