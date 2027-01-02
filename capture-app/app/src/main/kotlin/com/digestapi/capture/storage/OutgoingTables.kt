package com.digestapi.capture.storage

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import androidx.room3.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.ChangeState
import com.digestapi.capture.domain.ProblemKind
import kotlinx.coroutines.flow.Flow

enum class ChangeType { VERSION, WITHDRAWAL, RECOVERY, SYNONYM, UNDO_SYNONYM, CHECK }

/** Cambio pendiente de enviar. [subject] es un código o, en los sinónimos, su nombre. Los demás datos dependen del tipo. */
@Entity(tableName = "outgoing_change", indices = [Index("changeId", unique = true)])
data class OutgoingRow(
    @PrimaryKey(autoGenerate = true) val position: Long,
    val changeId: String,
    val type: ChangeType,
    val subject: String,
    val number: Int? = null,
    val allergen: Allergen? = null,
    val synonym: String? = null,
    /** Motivo de la retirada, o el sinónimo tal como se escribió. */
    val text: String? = null,
    val ingredientId: String? = null,
    val reviewer: String? = null,
    val at: Long? = null,
    val state: ChangeState = ChangeState.PENDING,
    val problem: ProblemKind? = null,
    val problemDetail: String? = null,
    val problemAt: Long? = null,
)

/** Ajustes del envío. Una sola fila. La clave no está aquí. */
@Entity(tableName = "settings")
data class SettingsRow(@PrimaryKey val id: Int, val wifiOnly: Boolean)

@Dao
interface OutgoingDao {
    @Insert
    suspend fun enqueue(changes: List<OutgoingRow>)

    @Query("SELECT * FROM outgoing_change ORDER BY position")
    fun queue(): Flow<List<OutgoingRow>>

    @Query("SELECT * FROM outgoing_change ORDER BY position")
    suspend fun queued(): List<OutgoingRow>

    @Query("SELECT * FROM outgoing_change WHERE changeId = :id")
    suspend fun queued(id: String): OutgoingRow?

    @Update
    suspend fun update(change: OutgoingRow)

    @Query("DELETE FROM outgoing_change WHERE changeId = :id")
    suspend fun dequeue(id: String)

    /** Con nulo, deja de estar en la cola. */
    @Transaction
    suspend fun finish(id: String, change: (OutgoingRow) -> OutgoingRow?) {
        val changed = change(queued(id) ?: return)
        if (changed == null) dequeue(id) else update(changed)
    }

    @Transaction
    suspend fun changeAll(change: (OutgoingRow) -> OutgoingRow) = queued().forEach { update(change(it)) }

    @Query("SELECT wifiOnly FROM settings WHERE id = 1")
    fun wifiOnly(): Flow<Boolean?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(settings: SettingsRow)
}

/**
 * Apunta lo que se aprobó antes de tener servidor. Los sinónimos van primero, para que el servidor ya los conozca, y las versiones de
 * cada producto, por su número.
 */
class QueueApproved : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        val id = "lower(hex(randomblob(16)))"
        listOf(
            """INSERT INTO outgoing_change (changeId, type, subject, text, ingredientId, at, state)
               SELECT $id, 'SYNONYM', name, originalName, ingredientId, createdAt, 'PENDING' FROM synonym ORDER BY name""",
            """INSERT INTO outgoing_change (changeId, type, subject, number, state)
               SELECT $id, 'VERSION', barcode, number, 'PENDING' FROM version ORDER BY barcode, number""",
            """INSERT INTO outgoing_change (changeId, type, subject, text, at, state)
               SELECT $id, 'WITHDRAWAL', barcode, withdrawnReason, withdrawnAt, 'PENDING' FROM product WHERE withdrawnAt IS NOT NULL ORDER BY barcode""",
            // Las que se dieron por buenas al aprobar van con su versión.
            """INSERT INTO outgoing_change (changeId, type, subject, number, allergen, synonym, reviewer, at, state)
               SELECT $id, 'CHECK', barcode, number, allergen, synonym, reviewer, checkedAt, 'PENDING' FROM allergen_check AS saved
               WHERE NOT EXISTS (
                 SELECT 1 FROM version WHERE version.barcode = saved.barcode AND version.number = saved.number AND approvedAt = checkedAt
               ) ORDER BY barcode, number, synonym, allergen""",
        ).forEach { connection.execSQL(it) }
    }
}
