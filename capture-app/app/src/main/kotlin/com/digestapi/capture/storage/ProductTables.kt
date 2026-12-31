package com.digestapi.capture.storage

import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Transaction
import androidx.room3.Update
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.Reason
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "product")
data class ProductRow(@PrimaryKey val barcode: String, val withdrawnAt: Long?, val withdrawnReason: String?)

@Entity(
    tableName = "version",
    primaryKeys = ["barcode", "number"],
    foreignKeys = [ForeignKey(ProductRow::class, ["barcode"], ["barcode"])],
)
data class VersionRow(
    val barcode: String,
    val number: Int,
    val name: String,
    val brand: String,
    val text: String,
    val reason: Reason,
    val reviewer: String,
    val approvedAt: Long,
    val tableVersion: String,
    val containsState: AnswerState,
    val tracesState: AnswerState,
)

@Entity(
    tableName = "version_item",
    primaryKeys = ["barcode", "number", "position"],
    foreignKeys = [ForeignKey(VersionRow::class, ["barcode", "number"], ["barcode", "number"])],
)
data class VersionItemRow(val barcode: String, val number: Int, val position: Int, val level: Int, val text: String)

@Entity(
    tableName = "version_allergen",
    primaryKeys = ["barcode", "number", "place", "allergen"],
    foreignKeys = [ForeignKey(VersionRow::class, ["barcode", "number"], ["barcode", "number"])],
)
data class VersionAllergenRow(val barcode: String, val number: Int, val place: Place, val allergen: Allergen)

@Entity(
    tableName = "version_photo",
    primaryKeys = ["barcode", "number", "position"],
    foreignKeys = [ForeignKey(VersionRow::class, ["barcode", "number"], ["barcode", "number"])],
)
data class VersionPhotoRow(val barcode: String, val number: Int, val position: Int, val file: String, val sha256: String)

/** Alias de quien revisa ahora. Una sola fila; cada versión guarda el suyo. */
@Entity(tableName = "reviewer")
data class ReviewerRow(@PrimaryKey val id: Int, val alias: String)

data class VersionRows(
    @Embedded val version: VersionRow,
    @Relation(parentColumns = ["barcode", "number"], entityColumns = ["barcode", "number"]) val items: List<VersionItemRow>,
    @Relation(parentColumns = ["barcode", "number"], entityColumns = ["barcode", "number"]) val allergens: List<VersionAllergenRow>,
    @Relation(parentColumns = ["barcode", "number"], entityColumns = ["barcode", "number"]) val photos: List<VersionPhotoRow>,
)

/** Las versiones solo se añaden: no hay forma de cambiarlas ni de borrarlas. */
@Dao
interface ProductDao {
    @Query("SELECT COUNT(*) FROM product WHERE withdrawnAt IS NULL")
    fun approvedCount(): Flow<Int>

    @Transaction
    @Query("SELECT * FROM version WHERE barcode = :barcode ORDER BY number")
    suspend fun versions(barcode: String): List<VersionRows>

    @Query("SELECT MAX(number) FROM version WHERE barcode = :barcode")
    suspend fun lastNumber(barcode: String): Int?

    @Query("SELECT file FROM version_photo")
    suspend fun photoFiles(): List<String>

    @Transaction
    @Query("SELECT * FROM product ORDER BY barcode")
    fun approved(): Flow<List<ProductRows>>

    @Query("SELECT barcode FROM product WHERE withdrawnAt IS NOT NULL")
    fun withdrawn(): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM product WHERE barcode = :barcode")
    suspend fun find(barcode: String): ProductRows?

    @Update
    suspend fun update(product: ProductRow)

    /** Cambia si está retirado. */
    @Transaction
    suspend fun change(barcode: String, change: (ProductRows) -> ProductRow): ProductRows? {
        update(change(find(barcode) ?: return null))
        return find(barcode)
    }

    @Query("SELECT alias FROM reviewer WHERE id = 1")
    fun reviewer(): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rename(reviewer: ReviewerRow)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(product: ProductRow)

    @Insert
    suspend fun insert(
        version: VersionRow,
        items: List<VersionItemRow>,
        allergens: List<VersionAllergenRow>,
        photos: List<VersionPhotoRow>,
    )

    @Transaction
    @Query("SELECT * FROM draft WHERE barcode = :barcode")
    suspend fun draft(barcode: String): DraftRows?

    @Query("DELETE FROM draft WHERE barcode = :barcode")
    suspend fun deleteDraft(barcode: String)

    @Insert
    suspend fun insertDraft(draft: DraftRow, photos: List<DraftPhotoRow>, items: List<DraftItemRow>, allergens: List<DraftAllergenRow>)

    @Insert
    suspend fun insertChecks(checks: List<AllergenCheckRow>)

    /** Falso, sin cambiar nada, si ya hay un borrador de ese código. */
    @Transaction
    suspend fun addDraft(rows: DraftRows): Boolean {
        if (draft(rows.draft.barcode) != null) return false
        insertDraft(rows.draft, rows.photos, rows.items, rows.allergens)
        return true
    }

    /** Crea la versión y quita el borrador, o no hace nada. Si el producto estaba retirado, deja de estarlo. */
    @Transaction
    suspend fun approve(barcode: String, checks: (number: Int) -> List<AllergenCheckRow>, version: (draft: DraftRows?, lastNumber: Int?) -> VersionRows) {
        val rows = version(draft(barcode), lastNumber(barcode))
        insert(ProductRow(barcode, null, null))
        update(ProductRow(barcode, null, null))
        insert(rows.version, rows.items, rows.allergens, rows.photos)
        insertChecks(checks(rows.version.number))
        deleteDraft(barcode)
    }
}
