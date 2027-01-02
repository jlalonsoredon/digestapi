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
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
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

/** Con qué se sustituye lo de un producto. */
class Replacement(val product: ProductRows, val checks: List<AllergenCheckRow>, val changes: List<OutgoingRow>, val draft: DraftRow?)

/** Las versiones solo se añaden. La única forma de quitarlas es [replace], al traer las del servidor. */
@Dao
interface ProductDao : OutgoingDao {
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
        return find(barcode)?.also { changed ->
            val withdrawal = changed.toProduct().withdrawal
            val code = Barcode.restore(barcode)
            enqueue(listOf((if (withdrawal == null) Change.Recovered(code) else Change.Withdrawn(code, withdrawal)).toRow()))
        }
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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(checks: List<AllergenCheckRow>)

    @Query("SELECT * FROM allergen_check WHERE barcode = :barcode")
    suspend fun checksOf(barcode: String): List<AllergenCheckRow>

    @Query("SELECT name FROM synonym")
    suspend fun synonymNames(): List<String>

    @Query("SELECT * FROM outgoing_change WHERE subject = :barcode AND type IN ('VERSION', 'WITHDRAWAL', 'RECOVERY', 'CHECK') ORDER BY position")
    suspend fun queuedOf(barcode: String): List<OutgoingRow>

    @Query("DELETE FROM allergen_check WHERE barcode = :barcode")
    suspend fun deleteChecks(barcode: String)

    @Query("DELETE FROM version_item WHERE barcode = :barcode")
    suspend fun deleteItems(barcode: String)

    @Query("DELETE FROM version_allergen WHERE barcode = :barcode")
    suspend fun deleteAllergens(barcode: String)

    @Query("DELETE FROM version_photo WHERE barcode = :barcode")
    suspend fun deletePhotos(barcode: String)

    @Query("DELETE FROM version WHERE barcode = :barcode")
    suspend fun deleteVersions(barcode: String)

    @Query("UPDATE draft SET reason = :reason, baseVersion = :baseVersion WHERE barcode = :barcode")
    suspend fun changeDraft(barcode: String, reason: Reason, baseVersion: Int?)

    /** Cambia todo lo de un producto, lo que falta por enviar de él y de qué versión parte su borrador. Devuelve lo que había. */
    @Transaction
    suspend fun replace(barcode: String, change: (saved: ProductRows?, queued: List<OutgoingRow>, checks: List<AllergenCheckRow>, draft: DraftRows?) -> Replacement): ProductRows? {
        val saved = find(barcode)
        val queued = queuedOf(barcode)
        val new = change(saved, queued, checksOf(barcode), draft(barcode))
        deleteChecks(barcode)
        deleteItems(barcode)
        deleteAllergens(barcode)
        deletePhotos(barcode)
        deleteVersions(barcode)
        insert(new.product.product)
        update(new.product.product)
        new.product.versions.forEach { insert(it.version, it.items, it.allergens, it.photos) }
        val names = synonymNames().toSet()
        insertMissing(new.checks.filter { it.synonym in names })
        queued.forEach { dequeue(it.changeId) }
        enqueue(new.changes)
        new.draft?.let { changeDraft(barcode, it.reason, it.baseVersion) }
        return saved
    }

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
        val code = Barcode.restore(barcode)
        if (find(barcode)?.product?.withdrawnAt != null) enqueue(listOf(Change.Recovered(code).toRow()))
        insert(ProductRow(barcode, null, null))
        update(ProductRow(barcode, null, null))
        insert(rows.version, rows.items, rows.allergens, rows.photos)
        insertChecks(checks(rows.version.number))
        enqueue(listOf(Change.VersionAdded(code, rows.version.number).toRow()))
        deleteDraft(barcode)
    }
}
