package com.digestapi.capture.domain

/** Ingrediente con las palabras de la etiqueta. Nivel 0 para los principales. */
data class ListItem(val text: String, val level: Int) {
    private val percentage get() = PERCENTAGE.find(text)?.takeIf { it.range.first > 0 }

    /** Lo escrito sin el porcentaje del final. */
    val name get() = percentage?.let { text.substring(0, it.range.first) } ?: text

    /** Porcentaje del final, si lo hay. */
    val quantity get() = percentage?.groupValues?.get(1)

    private companion object {
        val PERCENTAGE = Regex("\\s*\\(?\\s*((?:(?:m[ií]n|m[aá]x)\\.?\\s*)?\\d+(?:[.,]\\d+)?\\s*%)\\s*\\)?$", RegexOption.IGNORE_CASE)
    }
}

object IngredientList {
    private val HEADING = Regex("(?:^|(?<=\\n))\\s*ingredientes\\b\\s*:?", RegexOption.IGNORE_CASE)
    private val QUANTITY = Regex(
        "\\(\\s*(?:(?:m[ií]n|m[aá]x)(?:imo)?\\.?\\s*)?\\d+(?:[.,]\\d+)?\\s*(?:%|g|mg|ml)?\\s*\\)",
        RegexOption.IGNORE_CASE,
    )
    private val AND = Regex("(?<![\\p{L}\\p{N}])y(?:/o)?(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

    /** Propuesta de lista a partir del texto completo de la etiqueta. */
    fun parse(label: String): List<ListItem> {
        val text = LabelParts.of(label).ingredients.replace(HEADING, " ")
        val quantities = QUANTITY.findAll(text).associate { it.range.first to it.range.last }
        val ands = AND.findAll(text).associate { it.range.first to it.range.last }
        val items = mutableListOf<ListItem>()
        val current = StringBuilder()
        /** Un elemento por paréntesis abierto: si dentro de él hay unos dos puntos sin cerrar. */
        val colons = ArrayDeque(listOf(false))

        fun flush() {
            val written = current.trim().replace(Regex("\\s+"), " ")
            current.clear()
            if (written.none { it.isLetterOrDigit() }) return
            val level = colons.size - 1 + colons.count { it }
            items += ListItem(written, minOf(level, (items.lastOrNull()?.level ?: -1) + 1))
        }

        var index = 0
        while (index < text.length) {
            val char = text[index]
            val quantityEnd = quantities[index]
            val andEnd = ands[index]
            when {
                quantityEnd != null -> {
                    current.append(text, index, quantityEnd + 1)
                    index = quantityEnd
                }
                andEnd != null -> {
                    flush()
                    index = andEnd
                }
                char in "([" -> {
                    flush()
                    colons.addLast(false)
                }
                char in ")]" -> {
                    flush()
                    if (colons.size > 1) colons.removeLast()
                }
                char == ':' -> {
                    flush()
                    colons[colons.lastIndex] = true
                }
                char in ",;." && !isDecimal(text, index) -> {
                    flush()
                    colons[colons.lastIndex] = false
                }
                else -> current.append(char)
            }
            index++
        }
        flush()
        return items
    }

    private fun isDecimal(text: String, index: Int) =
        text[index] in ",." && text.getOrNull(index - 1)?.isDigit() == true && text.getOrNull(index + 1)?.isDigit() == true
}
