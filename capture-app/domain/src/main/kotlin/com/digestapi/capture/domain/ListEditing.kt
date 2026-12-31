package com.digestapi.capture.domain

/** Correcciones de la lista. Las palabras siguen siendo las de la etiqueta. */
object ListEditing {
    private const val SEPARATORS = ",;:. \n"
    private val SPACES = Regex("\\s+")
    private val QUANTITY = Regex("(?:(?:m[ií]n|m[aá]x)\\.?\\s*)?\\d+(?:[.,]\\d+)?\\s*(?:%|(?:g|mg|ml)\\b)", RegexOption.IGNORE_CASE)

    /** Une un ingrediente con el siguiente, con lo que haya entre los dos en [text]. */
    fun join(items: List<ListItem>, index: Int, text: String): List<ListItem> {
        require(index in 0 until items.lastIndex) { "No hay otro ingrediente con el que unirlo" }
        val joined = written(items, index, text) ?: "${items[index].text} ${items[index + 1].text}"
        return withoutGaps(items.take(index) + items[index].copy(text = joined) + items.drop(index + 2))
    }

    /** Las dos partes de cada corte posible. */
    fun splits(item: ListItem): List<Pair<String, String>> {
        val words = wordsOf(item.text)
        val quantities = QUANTITY.findAll(item.text).map { it.range }.toList()
        return (0 until words.lastIndex).mapNotNull { index ->
            val next = words[index + 1]
            val end = if (words[index].key == "y") words[index].range.first else next.range.first
            val left = item.text.substring(0, end).trimEnd('(', '[', *SEPARATORS.toCharArray())
            val right = item.text.substring(next.range.first).trimEnd(*SEPARATORS.toCharArray())
            if (next.key == "y" || left.isEmpty() || quantities.any { next.range.first in it }) null else left to withoutLooseEnd(right)
        }
    }

    /** Separa un ingrediente por el corte [split] de [splits]. */
    fun split(items: List<ListItem>, index: Int, split: Int): List<ListItem> {
        val (left, right) = splits(items[index])[split]
        return items.take(index) + items[index].copy(text = left) + items[index].copy(text = right) + items.drop(index + 1)
    }

    fun canIndent(items: List<ListItem>, index: Int) = index > 0 && items[index].level <= items[index - 1].level

    fun canOutdent(items: List<ListItem>, index: Int) = items[index].level > 0

    /** Lo mete dentro del anterior, con todo lo que lleva. */
    fun indent(items: List<ListItem>, index: Int): List<ListItem> {
        require(canIndent(items, index)) { "No puede ir dentro del anterior" }
        return moved(items, index, 1)
    }

    /** Lo saca un nivel, con todo lo que lleva. */
    fun outdent(items: List<ListItem>, index: Int): List<ListItem> {
        require(canOutdent(items, index)) { "Ya es un ingrediente principal" }
        return moved(items, index, -1)
    }

    private fun moved(items: List<ListItem>, index: Int, by: Int): List<ListItem> {
        val inside = items.drop(index + 1).takeWhile { it.level > items[index].level }.size
        return items.mapIndexed { at, item -> if (at in index..index + inside) item.copy(level = item.level + by) else item }
    }

    private fun written(items: List<ListItem>, index: Int, label: String): String? {
        val text = LabelParts.of(label).ingredients.replace(SPACES, " ")
        var from = 0
        var start = 0
        items.take(index + 2).forEachIndexed { at, item ->
            val found = text.indexOf(item.text, from)
            if (found < 0) return null
            if (at == index) start = found
            from = found + item.text.length
        }
        val joined = text.substring(start, from)
        val closing = text.getOrNull(from)
        return if (closing != null && closing in ")]" && opened(joined) > 0) joined + closing else joined
    }

    private fun opened(text: String) = text.count { it in "([" } - text.count { it in ")]" }

    private fun withoutLooseEnd(text: String): String {
        var result = text
        while (opened(result) < 0 && result.last() in ")]") result = result.dropLast(1).trimEnd()
        return result
    }

    private fun withoutGaps(items: List<ListItem>): List<ListItem> {
        var previous = -1
        return items.map { item -> item.copy(level = minOf(item.level, previous + 1)).also { previous = it.level } }
    }
}
