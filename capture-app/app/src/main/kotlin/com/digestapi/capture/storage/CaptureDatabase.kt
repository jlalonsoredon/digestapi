package com.digestapi.capture.storage

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.digestapi.capture.domain.BaseStatus
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.OffStatus
import com.digestapi.capture.domain.ReadState
import com.digestapi.capture.domain.Reason
import kotlinx.coroutines.flow.Flow

enum class AnswerState { LISTED, NONE_STATED, UNCHECKED }

enum class Place { CONTAINS, TRACES }

@Entity(tableName = "draft")
data class DraftRow(
    @PrimaryKey val barcode: String,
    val createdAt: Long,
    val reason: Reason,
    val baseVersion: Int?,
    val name: String,
    val brand: String,
    val text: String,
    val textEdited: Boolean,
    val itemsEdited: Boolean,
    val textConfirmed: Boolean,
    val itemsConfirmed: Boolean,
    val containsConfirmed: Boolean,
    val tracesConfirmed: Boolean,
    val containsState: AnswerState?,
    val tracesState: AnswerState?,
    val offStatus: OffStatus,
    @ColumnInfo(defaultValue = "UNCHECKED") val baseStatus: BaseStatus,
)

@Entity(
    tableName = "draft_photo",
    primaryKeys = ["barcode", "position"],
    foreignKeys = [ForeignKey(DraftRow::class, ["barcode"], ["barcode"], onDelete = ForeignKey.CASCADE)],
)
data class DraftPhotoRow(
    val barcode: String,
    val position: Int,
    val file: String,
    val cropLeft: Float,
    val cropTop: Float,
    val cropRight: Float,
    val cropBottom: Float,
    val blurry: Boolean,
    val text: String,
    val reading: ReadState,
)

@Entity(
    tableName = "draft_item",
    primaryKeys = ["barcode", "position"],
    foreignKeys = [ForeignKey(DraftRow::class, ["barcode"], ["barcode"], onDelete = ForeignKey.CASCADE)],
)
data class DraftItemRow(val barcode: String, val position: Int, val level: Int, val text: String)

@Entity(
    tableName = "draft_allergen",
    primaryKeys = ["barcode", "place", "allergen"],
    foreignKeys = [ForeignKey(DraftRow::class, ["barcode"], ["barcode"], onDelete = ForeignKey.CASCADE)],
)
data class DraftAllergenRow(val barcode: String, val place: Place, val allergen: Allergen)

data class DraftRows(
    @Embedded val draft: DraftRow,
    @Relation(parentColumns = ["barcode"], entityColumns = ["barcode"]) val photos: List<DraftPhotoRow>,
    @Relation(parentColumns = ["barcode"], entityColumns = ["barcode"]) val items: List<DraftItemRow>,
    @Relation(parentColumns = ["barcode"], entityColumns = ["barcode"]) val allergens: List<DraftAllergenRow>,
)

@Dao
interface DraftDao {
    @Transaction
    @Query("SELECT * FROM draft ORDER BY createdAt DESC, barcode")
    fun all(): Flow<List<DraftRows>>

    @Transaction
    @Query("SELECT * FROM draft WHERE barcode = :barcode")
    suspend fun find(barcode: String): DraftRows?

    @Query("SELECT file FROM draft_photo")
    suspend fun photoFiles(): List<String>

    @Query("DELETE FROM draft WHERE barcode = :barcode")
    suspend fun delete(barcode: String)

    @Insert
    suspend fun insert(draft: DraftRow, photos: List<DraftPhotoRow>, items: List<DraftItemRow>, allergens: List<DraftAllergenRow>)

    @Transaction
    suspend fun take(barcode: String): DraftRows? = find(barcode)?.also { delete(barcode) }

    @Transaction
    suspend fun replace(rows: DraftRows) {
        delete(rows.draft.barcode)
        insert(rows.draft, rows.photos, rows.items, rows.allergens)
    }

    @Transaction
    suspend fun change(barcode: String, change: (DraftRows) -> DraftRows): DraftRows? =
        find(barcode)?.let(change)?.also { replace(it) }
}

@Database(
    entities = [
        DraftRow::class, DraftPhotoRow::class, DraftItemRow::class, DraftAllergenRow::class,
        ProductRow::class, VersionRow::class, VersionItemRow::class, VersionAllergenRow::class, VersionPhotoRow::class, ReviewerRow::class,
        BackupStateRow::class, SynonymRow::class, AllergenCheckRow::class, OutgoingRow::class, SettingsRow::class,
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = QueueApproved::class),
    ],
)
abstract class CaptureDatabase : RoomDatabase() {
    abstract fun drafts(): DraftDao
    abstract fun products(): ProductDao
    abstract fun backups(): BackupDao
    abstract fun synonyms(): SynonymDao
    abstract fun outgoing(): OutgoingDao

    companion object {
        fun open(context: Context, name: String = "capture.db"): CaptureDatabase =
            Room.databaseBuilder<CaptureDatabase>(context, context.getDatabasePath(name).path).setDriver(BundledSQLiteDriver()).build()
    }
}
