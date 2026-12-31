package com.digestapi.capture.domain

import java.time.Instant

/** Otro nombre de un ingrediente de la tabla, elegido por el usuario. [name] es la forma con la que se compara. */
data class Synonym(val originalName: String, val ingredientId: String, val createdAt: Instant) {
    val name: String = nameKey(originalName)

    init {
        require(name.isNotEmpty()) { "Falta el nombre" }
        require(ingredientId.isNotBlank()) { "Falta el ingrediente" }
    }
}

/** Falso si, sin porcentajes, no queda ninguna palabra. */
val ListItem.canBeSynonym get() = nameKey(text).isNotEmpty()

/** Alérgeno que trae un sinónimo y que no está marcado en «Contiene». */
data class AllergenDoubt(val allergen: Allergen, val synonym: Synonym)

/** Quién miró esa duda en una versión y confirmó que está bien. */
data class AllergenCheck(
    val barcode: Barcode,
    val version: Int,
    val allergen: Allergen,
    val synonym: String,
    val reviewer: String,
    val at: Instant,
) {
    init {
        require(version >= 1) { "Las versiones empiezan en 1" }
        require(reviewer.isNotBlank()) { "Falta quién lo revisa" }
    }
}

/** Nombre sin reconocer y productos aprobados que lo llevan en alguna de sus versiones. */
data class NewIngredient(val name: String, val products: List<Product>) {
    companion object {
        fun of(products: List<Product>, table: IngredientTable): List<NewIngredient> =
            products.flatMap { product -> product.versions.flatMap { table.unrecognized(it.items) }.map { it to product } }
                .groupBy { (item, _) -> nameKey(item.text) }.filterKeys { it.isNotEmpty() }.toSortedMap().values
                .map { found -> NewIngredient(found.first().first.name, found.map { it.second }.distinct()) }
    }
}

/** Alérgenos que un sinónimo trae a esta versión y que nadie ha marcado ni revisado. */
fun Version.doubts(table: IngredientTable, checks: List<AllergenCheck>): List<AllergenDoubt> {
    val checked = checks.filter { it.barcode == barcode && it.version == number }.map { it.allergen to it.synonym }.toSet()
    return doubts(items, contains, table).filter { (it.allergen to it.synonym.name) !in checked }
}

/** Lo que trae un sinónimo y se va a aprobar sin marcar. */
fun Draft.doubts(table: IngredientTable): List<AllergenDoubt> = doubts(items, contains, table)

private fun doubts(items: List<ListItem>, contains: AllergenAnswer?, table: IngredientTable): List<AllergenDoubt> {
    val marked = (contains as? AllergenAnswer.Listed)?.allergens.orEmpty()
    return items.flatMap { table.synonymAllergens(it.text) }.distinct().filter { it.allergen !in marked }
}

/** Efecto de guardar o deshacer un sinónimo: si cambia algo de lo ya revisado, hay que volver a la lista. */
fun Draft.relinked(before: IngredientTable, after: IngredientTable): Draft {
    fun seen(table: IngredientTable) = items.map { table.recognize(it.text)?.id } to AllergenProposal.of(text, table, items)
    return if (Step.LIST in confirmed && seen(before) != seen(after)) reviewAgain() else this
}
