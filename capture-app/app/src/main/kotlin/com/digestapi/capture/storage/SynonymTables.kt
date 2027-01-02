package com.digestapi.capture.storage

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.ChangeState
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "synonym")
data class SynonymRow(@PrimaryKey val name: String, val originalName: String, val ingredientId: String, val createdAt: Long)

/** Dudas ya miradas. Se borran con su sinónimo. */
@Entity(
    tableName = "allergen_check",
    primaryKeys = ["barcode", "number", "allergen", "synonym"],
    foreignKeys = [
        ForeignKey(VersionRow::class, ["barcode", "number"], ["barcode", "number"]),
        ForeignKey(SynonymRow::class, ["name"], ["synonym"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("synonym")],
)
data class AllergenCheckRow(
    val barcode: String,
    val number: Int,
    val allergen: Allergen,
    val synonym: String,
    val reviewer: String,
    val checkedAt: Long,
)

@Dao
interface SynonymDao : OutgoingDao {
    @Query("SELECT * FROM synonym ORDER BY name")
    fun synonyms(): Flow<List<SynonymRow>>

    @Query("SELECT * FROM synonym ORDER BY name")
    suspend fun savedSynonyms(): List<SynonymRow>

    @Query("SELECT * FROM allergen_check ORDER BY barcode, number, synonym, allergen")
    fun checks(): Flow<List<AllergenCheckRow>>

    @Query("SELECT * FROM allergen_check ORDER BY barcode, number, synonym, allergen")
    suspend fun savedChecks(): List<AllergenCheckRow>

    /** Sustituye a uno guardado cuyo ingrediente ya no está en la tabla. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSynonyms(synonyms: List<SynonymRow>)

    @Query("DELETE FROM synonym WHERE name = :name")
    suspend fun deleteSynonym(name: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChecks(checks: List<AllergenCheckRow>): List<Long>

    @Query("SELECT * FROM outgoing_change WHERE subject = :name AND type IN ('SYNONYM', 'UNDO_SYNONYM') ORDER BY position")
    suspend fun queuedOf(name: String): List<OutgoingRow>

    /** Cambia lo que falta por enviar de un sinónimo, solo si está en conflicto. */
    @Transaction
    suspend fun settle(name: String, change: (queued: List<OutgoingRow>) -> List<OutgoingRow>) {
        val queued = queuedOf(name)
        if (queued.none { it.state == ChangeState.CONFLICT }) return
        val changed = change(queued)
        queued.forEach { dequeue(it.changeId) }
        enqueue(changed)
    }

    /** Guarda y apunta las que no estaban. */
    @Transaction
    suspend fun confirm(checks: List<AllergenCheckRow>) {
        val added = checks.zip(insertChecks(checks)).filter { (_, row) -> row != IGNORED }.map { it.first }
        enqueue(added.map { Change.Checked(it.toCheck()).toRow() })
    }

    @Transaction
    @Query("SELECT * FROM draft")
    suspend fun savedDrafts(): List<DraftRows>

    @Update
    suspend fun updateDraft(draft: DraftRow)

    @Query("DELETE FROM draft_allergen WHERE barcode = :barcode")
    suspend fun deleteDraftAllergens(barcode: String)

    @Insert
    suspend fun insertDraftAllergens(allergens: List<DraftAllergenRow>)

    /** Cambia los sinónimos y, a la vez, los borradores a los que afecte. */
    @Transaction
    suspend fun changeSynonyms(relinker: Relinker, change: suspend (saved: List<SynonymRow>) -> Unit) {
        val before = savedSynonyms()
        change(before)
        val after = savedSynonyms()
        if (before != after) relink(relinker(before, after))
    }

    /** Lo mismo cuando lo que cambia es la tabla. */
    @Transaction
    suspend fun relinkDrafts(relinker: Relinker) {
        val synonyms = savedSynonyms()
        relink(relinker(synonyms, synonyms))
    }

    @Query("SELECT DISTINCT subject FROM outgoing_change WHERE type IN ('SYNONYM', 'UNDO_SYNONYM')")
    suspend fun waiting(): List<String>

    @Transaction
    suspend fun status() = SynonymStatus(savedSynonyms().associateBy { it.name }, waiting().toSet())

    @Transaction
    suspend fun relink(relinked: (DraftRows) -> DraftRows) {
        savedDrafts().forEach { found ->
            val draft = relinked(found)
            if (draft == found) return@forEach
            updateDraft(draft.draft)
            deleteDraftAllergens(draft.draft.barcode)
            insertDraftAllergens(draft.allergens)
        }
    }
}

/** Lo que devuelve la base por una fila que ya estaba. */
private const val IGNORED = -1L

/** Los sinónimos en un momento y los nombres que tienen algo por enviar. */
class SynonymStatus internal constructor(internal val saved: Map<String, SynonymRow>, internal val waiting: Set<String>)

/** Con los sinónimos de antes y de después, cómo queda cada borrador. */
typealias Relinker = (before: List<SynonymRow>, after: List<SynonymRow>) -> (DraftRows) -> DraftRows
