package com.digestapi.readingtest.scoring

/** Lee el texto correcto `NN.txt`. Lo que falta o no se reconoce es un error, nunca «no indica ninguno». */
object LabelFile {
    private const val NONE = "no indica ninguno"

    fun parse(id: String, content: String, table: IngredientTable): LabelReference {
        fun line(field: String) = requireNotNull(
            content.lineSequence().firstOrNull { it.startsWith("$field:") },
        ) { "Etiqueta $id: falta $field" }.substringAfter(':').trim()

        fun allergens(field: String): Set<Allergen> {
            val value = line(field)
            if (value == NONE) return emptySet()
            return value.split(',').flatMapTo(mutableSetOf()) { name ->
                table.find(name).keys.also { require(it.isNotEmpty()) { "Etiqueta $id: «$name» no es un alérgeno conocido" } }
            }
        }
        return LabelReference(
            id,
            line("INGREDIENTES"),
            mapOf(Place.INGREDIENTS to allergens("CONTIENE"), Place.TRACES to allergens("TRAZAS")),
        )
    }
}
