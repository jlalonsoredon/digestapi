package com.digestapi.capture.storage

import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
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
                dao.insertSynonyms(listOf(synonym.toRow()))
                saved = true
            }
        }
        return saved
    }

    suspend fun undo(name: String, table: IngredientTable) = dao.changeSynonyms(relinking(table)) { dao.deleteSynonym(name) }

    suspend fun confirm(checks: List<AllergenCheck>) = dao.insertChecks(checks.map { it.toRow() })
}

internal fun relinking(table: IngredientTable): Relinker = { before, after ->
    val old = table.withSynonyms(before.map { it.toSynonym() })
    val new = table.withSynonyms(after.map { it.toSynonym() });
    { rows ->
        val draft = rows.toDraft()
        val changed = draft.relinked(old, new)
        if (changed == draft) rows else changed.toRows()
    }
}

internal fun Synonym.toRow() = SynonymRow(name, originalName, ingredientId, createdAt.toEpochMilli())

internal fun SynonymRow.toSynonym() = Synonym(originalName, ingredientId, Instant.ofEpochMilli(createdAt))

internal fun AllergenCheck.toRow() = AllergenCheckRow(barcode.value, version, allergen, synonym, reviewer, at.toEpochMilli())

internal fun AllergenCheckRow.toCheck() =
    AllergenCheck(Barcode.restore(barcode), number, allergen, synonym, reviewer, Instant.ofEpochMilli(checkedAt))
