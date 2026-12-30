package com.digestapi.readingtest.scoring

/** Porcentaje con dos decimales, cortado y no redondeado: 94,999 no puede parecer 95. */
fun percent(correct: Int, total: Int): String {
    val hundredths = if (total == 0) 0L else correct * 10_000L / total
    return "${hundredths / 100},${(hundredths % 100).toString().padStart(2, '0')} %"
}

/** Informe en Markdown: resumen por lector y, en cada etiqueta, los fallos con el texto correcto y el leído. */
fun reportText(
    results: List<ReaderResult>,
    references: List<LabelReference>,
    readings: List<Reading>,
    warnings: List<String>,
): String = buildString {
    appendLine("# Informe de la prueba de lectura\n")
    warnings.forEach { appendLine("**Aviso:** $it\n") }
    appendLine("| Lector | Etiquetas bien en alérgenos | Ingredientes bien | Porcentaje | Pasa |")
    appendLine("|---|---|---|---|---|")
    results.forEach {
        val passes = if (it.passes) "sí" else "no"
        val share = percent(it.ingredientsCorrect, it.ingredientsTotal)
        appendLine(
            "| ${it.reader} | ${it.allergenLabelsCorrect}/${it.labels.size} | " +
                "${it.ingredientsCorrect}/${it.ingredientsTotal} | $share | $passes |",
        )
    }
    val texts = readings.associate { (it.reader to it.labelId) to it.text }
    results.forEach { result ->
        appendLine("\n## ${result.reader}")
        result.labels.zip(references).forEach { (label, reference) ->
            appendLabel(label, reference, texts[result.reader to label.labelId])
        }
    }
}

private fun StringBuilder.appendLabel(label: LabelResult, reference: LabelReference, read: String?) {
    val correct = label.ingredients.matched.size
    val total = correct + label.ingredients.missed.size
    appendLine("\n### ${label.labelId}: $correct/$total, ${percent(correct, total)}\n")
    if (label.hasReading) {
        val faults = label.allergens.missed.map { "omitido: ${it.allergen.label} (${it.place.label})" } +
            label.allergens.invented.map { "inventado: ${it.allergen.label} (${it.place.label})" }
        appendLine("- Alérgenos: ${faults.ifEmpty { listOf("bien") }.joinToString("; ")}")
        appendLine("- Ingredientes mal leídos: ${label.ingredients.missed.ifEmpty { listOf("ninguno") }.joinToString("; ")}")
        appendLine("- Signos mal leídos: ${label.ingredients.signErrors}")
        appendLine("- Texto sobrante: ${label.ingredients.leftover.ifEmpty { listOf("ninguno") }.joinToString("; ")}")
    } else {
        appendLine("- **sin lectura**")
    }
    appendLine("- Correcto: ${reference.ingredientsText}")
    if (read != null) appendLine("- Leído: ${read.trim().replace(Regex("\\s*\\n\\s*"), " / ")}")
}
