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
interface SynonymDao {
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
    suspend fun insertChecks(checks: List<AllergenCheckRow>)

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
        if (before == after) return
        val relinked = relinker(before, after)
        savedDrafts().forEach { found ->
            val draft = relinked(found)
            if (draft == found) return@forEach
            updateDraft(draft.draft)
            deleteDraftAllergens(draft.draft.barcode)
            insertDraftAllergens(draft.allergens)
        }
    }
}

/** Con los sinónimos de antes y de después, cómo queda cada borrador. */
typealias Relinker = (before: List<SynonymRow>, after: List<SynonymRow>) -> (DraftRows) -> DraftRows
