package com.digestapi.capture.ui.synonyms

import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.AllergenDoubt
import com.digestapi.capture.domain.Ingredient
import com.digestapi.capture.domain.NewIngredient
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.doubts
import com.digestapi.capture.ui.review.ReviewModel
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** Producto aprobado al que un sinónimo trae alérgenos sin marcar. */
data class DoubtfulProduct(val version: Version, val doubts: List<AllergenDoubt>)

/** [closeSearch] y [closeDoubt] cierran su pantalla cuando ya está guardado. */
class SynonymModel(
    services: CaptureServices,
    scope: CoroutineScope,
    private val review: ReviewModel,
    private val closeSearch: (name: String) -> Unit,
    private val closeDoubt: (Version) -> Unit,
) {
    private val store = services.synonyms
    private val products = services.products

    /** Nulos hasta que se leen. */
    val synonyms: StateFlow<List<Synonym>?> = store.synonyms.stateIn(scope, SharingStarted.Eagerly, null)

    val newIngredients: StateFlow<List<NewIngredient>?> =
        combine(products.approved, review.table.filterNotNull()) { products, table -> NewIngredient.of(products, table) }
            .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    val doubtful: StateFlow<List<DoubtfulProduct>?> =
        combine(products.approved, review.table.filterNotNull(), store.checks) { products, table, checks ->
            products.filter { it.withdrawal == null }.map { it.versions.last() }.map { DoubtfulProduct(it, it.doubts(table, checks)) }
                .filter { it.doubts.isNotEmpty() }
        }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    fun save(name: String, ingredient: Ingredient) = review.enqueue {
        store.save(Synonym(name, ingredient.id, now()), review.currentTable())
        closeSearch(name)
    }

    fun undo(name: String) = review.enqueue { store.undo(name, review.currentTable()) }

    /** El usuario ha mirado la foto y la versión está bien como está. [alias], si aún no se había escrito. */
    fun accept(seen: DoubtfulProduct, alias: String?) = review.enqueue {
        if (!alias.isNullOrBlank()) products.rename(alias)
        val reviewer = products.reviewer.first() ?: return@enqueue
        val at = now()
        store.confirm(seen.doubts.map { AllergenCheck(seen.version.barcode, seen.version.number, it.allergen, it.synonym.name, reviewer, at) })
        closeDoubt(seen.version)
    }

    private fun now() = Instant.now().truncatedTo(ChronoUnit.MILLIS)
}
