package com.digestapi.capture.storage

import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

/** Fecha de la última copia terminada. Una sola fila. */
@Entity(tableName = "backup_state")
data class BackupStateRow(@PrimaryKey val id: Int, val lastBackupAt: Long)

data class ProductRows(
    @Embedded val product: ProductRow,
    @Relation(entity = VersionRow::class, parentColumns = ["barcode"], entityColumns = ["barcode"]) val versions: List<VersionRows>,
)

@Dao
interface BackupDao {
    @Query("SELECT lastBackupAt FROM backup_state WHERE id = 1")
    fun lastBackup(): Flow<Long?>

    @Query("SELECT approvedAt FROM version")
    fun approvals(): Flow<List<Long>>

    @Transaction
    @Query("SELECT * FROM product ORDER BY barcode")
    suspend fun products(): List<ProductRows>

    @Query("SELECT barcode FROM product")
    suspend fun barcodes(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun finished(state: BackupStateRow)

    @Insert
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

    @Query("UPDATE draft SET reason = :reason, baseVersion = :baseVersion WHERE barcode = :barcode")
    suspend fun changeDraft(barcode: String, reason: String, baseVersion: Int?)

    /**
     * Añade los productos que no están y devuelve sus códigos. [continued] adapta el borrador que hubiera de uno de ellos.
     * Si no había ninguno, todo lo que queda está en esa copia y su fecha pasa a ser la de la última.
     */
    @Transaction
    suspend fun restore(products: List<ProductRows>, copiedAt: Long, continued: (DraftRows, last: Int) -> DraftRows): Set<String> {
        val existing = barcodes().toSet()
        val added = products.filter { it.product.barcode !in existing }
        added.forEach { rows ->
            insert(rows.product)
            rows.versions.forEach { insert(it.version, it.items, it.allergens, it.photos) }
            draft(rows.product.barcode)?.let { found ->
                val draft = continued(found, rows.versions.maxOf { it.version.number }).draft
                changeDraft(draft.barcode, draft.reason.name, draft.baseVersion)
            }
        }
        if (existing.isEmpty() && added.isNotEmpty()) finished(BackupStateRow(1, copiedAt))
        return added.map { it.product.barcode }.toSet()
    }
}
