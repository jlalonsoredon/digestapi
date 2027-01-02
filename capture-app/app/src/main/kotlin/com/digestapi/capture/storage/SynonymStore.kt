package com.digestapi.capture.storage

import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.relinked
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SynonymStore(database: CaptureDatabase) {
    private val dao = database.synonyms()

    val synonyms: Flow<List<Synonym>> = dao.synonyms().map { rows -> rows.map { it.toSynonym() } }

    val checks: Flow<List<AllergenCheck>> = dao.checks().map { rows -> rows.map { it.toCheck() } }

    /** Falso, sin cambiar nada, si ese nombre ya se reconoce. Los borradores a los que afecte cambian a la vez. */
    suspend fun save(synonym: Synonym, table: IngredientTable): Boolean {
        var saved = false
        dao.changeSynonyms(relinking(table)) { known ->
            if (table.withSynonyms(known.map { it.toSynonym() }).recognize(synonym.name) == null) {
                val replaced = known.filter { it.name == synonym.name }.map { Change.SynonymUndone(it.name) }
                dao.insertSynonyms(listOf(synonym.toRow()))
                dao.enqueue((replaced + Change.SynonymSaved(synonym)).map { it.toRow() })
                saved = true
            }
        }
        return saved
    }

    suspend fun undo(name: String, table: IngredientTable) = dao.changeSynonyms(relinking(table)) { known ->
        if (known.any { it.name == name }) {
            dao.deleteSynonym(name)
            dao.enqueue(listOf(Change.SynonymUndone(name).toRow()))
        }
    }

    /** El servidor tiene ese nombre como otro ingrediente: se deshace allí y se manda el de aquí. */
    suspend fun sendMine(name: String) = dao.settle(name) { queued ->
        listOf(Change.SynonymUndone(name).toRow()) + queued.map { it.toOutgoing().change.toRow() }
    }

    /** Se queda el del servidor, [ingredientId], y no se manda nada. */
    suspend fun keepServer(name: String, ingredientId: String, table: IngredientTable) = dao.changeSynonyms(relinking(table)) { known ->
        var mine: Synonym? = null
        dao.settle(name) { queued ->
            mine = queued.firstNotNullOfOrNull { (it.toOutgoing().change as? Change.SynonymSaved)?.synonym }
            emptyList()
        }
        // También si aquí ya se había deshecho: el del servidor sigue en pie.
        mine?.let { synonym -> dao.insertSynonyms(listOf((known.find { it.name == name } ?: synonym.toRow()).copy(ingredientId = ingredientId))) }
    }

    /** Los borradores a los que afecte el cambio de tabla se revisan otra vez. */
    suspend fun changeTable(old: IngredientTable, new: IngredientTable) = dao.relinkDrafts(relinking(old, new))

    suspend fun status(): SynonymStatus = dao.status()

    /**
     * Deja los sinónimos como en el servidor, que tiene [found]. No toca los que tienen algo por enviar ni los que han cambiado aquí desde
     * [before], que es de antes de preguntar.
     */
    suspend fun follow(found: List<Synonym>, before: SynonymStatus, table: IngredientTable) = dao.changeSynonyms(relinking(table)) { known ->
        val now = known.associateBy { it.name }
        val there = found.associateBy { it.name }
        val waiting = before.waiting + dao.status().waiting
        val settled = (now.keys + there.keys).filter { it !in waiting && now[it] == before.saved[it] }
        dao.insertSynonyms(settled.mapNotNull { there[it] }.filter { it.ingredientId != now[it.name]?.ingredientId }.map { it.toRow() })
        settled.filter { it !in there }.forEach { dao.deleteSynonym(it) }
    }

    suspend fun confirm(checks: List<AllergenCheck>) = dao.confirm(checks.map { it.toRow() })
}

internal fun relinking(table: IngredientTable, changed: IngredientTable = table): Relinker = { before, after ->
    val old = table.withSynonyms(before.map { it.toSynonym() })
    val new = changed.withSynonyms(after.map { it.toSynonym() });
    { rows ->
        val draft = rows.toDraft()
        val relinked = draft.relinked(old, new)
        if (relinked == draft) rows else relinked.toRows()
    }
}

internal fun Synonym.toRow() = SynonymRow(name, originalName, ingredientId, createdAt.toEpochMilli())

internal fun SynonymRow.toSynonym() = Synonym(originalName, ingredientId, Instant.ofEpochMilli(createdAt))

internal fun AllergenCheck.toRow() = AllergenCheckRow(barcode.value, version, allergen, synonym, reviewer, at.toEpochMilli())

internal fun AllergenCheckRow.toCheck() =
    AllergenCheck(Barcode.restore(barcode), number, allergen, synonym, reviewer, Instant.ofEpochMilli(checkedAt))
