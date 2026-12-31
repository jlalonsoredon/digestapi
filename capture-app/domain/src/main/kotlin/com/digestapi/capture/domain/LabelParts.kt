package com.digestapi.capture.domain

/** Las tres partes de una etiqueta. Lo que no se reconoce como frase de alérgenos se queda en los ingredientes. */
data class LabelParts(val ingredients: String, val contains: String, val traces: String) {
    companion object {
        private val BROKEN_WORD = Regex("(?<=\\p{L})-[ \\t]*\\r?\\n\\s*(?=\\p{L})")
        private val TRACES = Regex("\\bpueden?\\s+contener\\b|\\bcontienen?\\s+trazas\\b", RegexOption.IGNORE_CASE)
        private val CONTAINS = Regex("\\bcontienen?\\b", RegexOption.IGNORE_CASE)
        private val HEADING = Regex("\\bingredientes\\b", RegexOption.IGNORE_CASE)

        fun of(label: String): LabelParts {
            val text = label.replace(BROKEN_WORD, "")
            val starts = sortedMapOf(0 to Part.INGREDIENTS)
            HEADING.findAll(text).filter { startsSentence(text, it.range.first) }.forEach { starts[it.range.first] = Part.INGREDIENTS }
            CONTAINS.findAll(text).filter { startsSentence(text, it.range.first) }.forEach { starts[it.range.first] = Part.CONTAINS }
            TRACES.findAll(text).forEach { starts[it.range.first] = Part.TRACES }
            val ends = starts.keys.drop(1) + text.length
            val parts = starts.entries.zip(ends) { (start, part), end -> part to text.substring(start, end).trim() }
            fun joined(part: Part) = parts.filter { it.first == part && it.second.isNotEmpty() }.joinToString("\n") { it.second }
            return LabelParts(joined(Part.INGREDIENTS), joined(Part.CONTAINS), joined(Part.TRACES))
        }

        /** Tras un punto, al principio, o en una línea nueva fuera de un paréntesis. */
        private fun startsSentence(text: String, index: Int): Boolean {
            val before = text.substring(0, index)
            val previous = before.trimEnd()
            if (previous.isEmpty() || previous.last() == '.') return true
            val open = before.count { it in "([" } > before.count { it in ")]" }
            return !open && '\n' in before.substring(previous.length)
        }
    }

    private enum class Part { INGREDIENTS, CONTAINS, TRACES }
}
