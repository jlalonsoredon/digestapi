package com.digestapi.readingtest.scoring

data class MatchResult(
    val matched: List<String>,
    val missed: List<String>,
    val leftover: List<String>,
    val signErrors: Int,
)

/** Busca los ingredientes completos y en orden dentro de la lectura, con el mayor número de aciertos. */
object IngredientMatcher {
    fun match(expected: String, read: String): MatchResult {
        val items = IngredientSplitter.split(expected)
        val source = splitPlaces(clean(read)).getValue(Place.INGREDIENTS)
        val text = Compact.of(source)
        val hits = Search(items.map { Compact.of(it).chars }, text).best()
        val (matched, missed) = items.withIndex().partition { it.index in hits }
        return MatchResult(
            matched.map { it.value },
            missed.map { it.value },
            leftover(source, text, hits.values),
            distance(separators(clean(expected)), separators(source)),
        )
    }

    private fun leftover(source: String, text: Compact, hits: Collection<IntRange>): List<String> {
        val used = BooleanArray(source.length)
        hits.forEach { hit -> hit.forEach { used[text.positions[it]] = true } }
        val rest = source.indices.joinToString("") { index ->
            when {
                used[index] || source.isLoneY(index) -> "\u0000"
                source[index] in SIGNS && !source.isDecimalSeparator(index) -> "\u0000"
                else -> source[index].toString()
            }
        }
        return rest.split('\u0000').map { it.trim() }.filter { part -> part.any { it.isLetterOrDigit() } }
    }

    private fun distance(expected: List<Char>, read: List<Char>): Int {
        var previous = IntArray(read.size + 1) { it }
        expected.forEachIndexed { row, sign ->
            val current = IntArray(read.size + 1)
            current[0] = row + 1
            read.forEachIndexed { column, other ->
                val replaced = previous[column] + if (sign == other) 0 else 1
                current[column + 1] = minOf(replaced, previous[column + 1] + 1, current[column] + 1)
            }
            previous = current
        }
        return previous.last()
    }
}

/** Texto en minúsculas, solo con letras, números, porcentajes y separadores decimales. */
private class Compact(val chars: String, val positions: List<Int>) {
    /** Si entre este carácter y el anterior había algo que no cuenta, o es un extremo. */
    fun isBoundary(index: Int) =
        index == 0 || index == chars.length || positions[index] != positions[index - 1] + 1

    companion object {
        fun of(source: String): Compact {
            val positions = source.indices.filter {
                source[it].isLetterOrDigit() || source[it] == '%' || source.isDecimalSeparator(it)
            }
            return Compact(positions.map { source[it].lowercaseChar() }.joinToString(""), positions)
        }
    }
}

private class Search(private val items: List<String>, private val text: Compact) {
    /** [glued]: el acierto anterior acaba dentro de una palabra, así que otro tiene que empezar justo ahí. */
    private data class State(val item: Int, val from: Int, val glued: Boolean)

    private class Choice(val hits: Int, val range: IntRange?, val next: State?)

    private val memo = HashMap<State, Choice>()

    fun best(): Map<Int, IntRange> {
        val hits = LinkedHashMap<Int, IntRange>()
        var state: State? = State(0, 0, glued = false)
        while (state != null) {
            val choice = solve(state)
            choice.range?.let { hits[state.item] = it }
            state = choice.next
        }
        return hits
    }

    private fun solve(state: State): Choice = memo[state] ?: compute(state).also { memo[state] = it }

    private fun compute(state: State): Choice {
        if (state.item == items.size) return Choice(if (state.glued) IMPOSSIBLE else 0, null, null)
        val skipped = state.copy(item = state.item + 1)
        var best = Choice(solve(skipped).hits, null, skipped)
        val word = items[state.item]
        var start = text.chars.indexOf(word, state.from)
        while (start >= 0) {
            val end = start + word.length
            if (if (state.glued) start == state.from else text.isBoundary(start)) {
                val next = State(state.item + 1, end, glued = !text.isBoundary(end))
                val hits = solve(next).hits + 1
                if (hits > best.hits || hits == best.hits && best.range == null) {
                    best = Choice(hits, start until end, next)
                }
            }
            if (state.glued) break
            start = text.chars.indexOf(word, start + 1)
        }
        return best
    }

    private companion object {
        const val IMPOSSIBLE = -1_000_000
    }
}
