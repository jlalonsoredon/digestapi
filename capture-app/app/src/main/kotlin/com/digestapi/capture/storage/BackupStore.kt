package com.digestapi.capture.storage

import com.digestapi.capture.domain.Backup
import com.digestapi.capture.domain.BackupException
import com.digestapi.capture.domain.BackupFormat
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.domain.Withdrawal
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Archivo elegido por el usuario. */
interface BackupFile {
    fun output(): OutputStream
    fun input(): InputStream

    /** Quita lo que haya quedado a medias, si se puede. */
    fun discard()
}

/** [conflicts] son los nombres que aquí ya son otro ingrediente: se ha conservado lo del móvil. */
data class Restored(val added: Int, val kept: Int, val synonyms: Int = 0, val conflicts: List<String> = emptyList())

class BackupStore(database: CaptureDatabase, private val photos: PhotoStore) {
    private val dao = database.backups()

    val lastBackup: Flow<Instant?> = dao.lastBackup().map { it?.let(Instant::ofEpochMilli) }

    /** Fecha de aprobación de cada versión, también de los productos retirados. */
    val approvals: Flow<List<Instant>> = dao.approvals().map { dates -> dates.map(Instant::ofEpochMilli) }

    /** Guarda todo lo aprobado y devuelve cuántos productos son. Solo cuenta como copia después de volver a leer el archivo. */
    suspend fun save(file: BackupFile, table: IngredientTable, at: Instant): Int = withContext(Dispatchers.IO + NonCancellable) {
        val backup = with(dao.contents()) {
            Backup(Instant.ofEpochMilli(at.toEpochMilli()), products.map { it.toProduct() }, synonyms.map { it.toSynonym() }, checks.map { it.toCheck() })
        }
        try {
            BufferedOutputStream(file.output()).use { out ->
                BackupFormat.write(out, backup, table) { photos.file(it.file).inputStream() }
            }
            val read = try {
                file.input().buffered().use { input -> BackupFormat.read(input) { _, _ -> } }
            } catch (problem: BackupException) {
                throw IOException("La copia guardada no se puede leer", problem)
            }
            if (read != backup.withFiles { "${it.sha256}.jpg" }) throw IOException("La copia guardada no coincide con lo aprobado")
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            file.discard()
            throw failure
        }
        dao.finished(BackupStateRow(1, backup.createdAt.toEpochMilli()))
        backup.products.size
    }

    /**
     * Añade los productos y los sinónimos que faltan. Las fotos se guardan mientras se comprueba el archivo; la base solo cambia, de una vez, si
     * todo vale. Las que no hagan falta se quitan, y si la app se corta, se limpian al volver a abrirla.
     */
    suspend fun restore(file: BackupFile, now: Instant, table: IngredientTable): Restored = withContext(Dispatchers.IO + NonCancellable) {
        val stored = mutableSetOf<String>()
        try {
            val received = mutableMapOf<String, String>()
            val taken = mutableSetOf<String>()
            val backup = file.input().buffered().use { input ->
                BackupFormat.read(input) { sha256, content -> received[sha256] = photos.receive(content).also { stored += it } }
            }
            // Cada versión tiene sus propios ficheros, aunque dos lleven la misma foto.
            val own = backup.withFiles { photo ->
                val file = received.getValue(photo.sha256)
                if (taken.add(file)) file else photos.copy(file).also { stored += it }
            }
            val copy = BackupRows(own.products.map { it.toRows() }, own.synonyms.map { it.toRow() }, own.checks.map { it.toRow() })
            var missing = emptyList<Synonym>()
            var conflicts = emptyList<Synonym>()
            val added = dao.restore(
                copy,
                minOf(backup.createdAt, now).toEpochMilli(),
                relinking(table),
                missing = { saved ->
                    val mine = saved.associate { it.name to it.ingredientId }
                    val linked = table.withSynonyms(saved.map { it.toSynonym() })
                    fun here(synonym: Synonym) = mine[synonym.name] ?: linked.recognize(synonym.name)?.id
                    missing = own.synonyms.filter { here(it) == null }
                    conflicts = own.synonyms.filter { here(it) != null && here(it) != it.ingredientId }
                    missing.map { it.toRow() }
                },
                continued = { draft, last -> draft.toDraft().continuing(last).toRows() },
            )
            val used = own.products.filter { it.barcode.value in added }.flatMap { it.versions }.flatMap { it.photos }.map { it.file }.toSet()
            (stored - used).forEach { photos.delete(it) }
            Restored(added.size, own.products.size - added.size, missing.size, conflicts.map { it.originalName })
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            stored.forEach { photos.delete(it) }
            throw failure
        }
    }
}

private fun Backup.withFiles(name: (VersionPhoto) -> String) = copy(
    products = products.map { product ->
        product.copy(versions = product.versions.map { version -> version.withPhotos(version.photos.map { it.copy(file = name(it)) }) })
    },
)

internal fun ProductRows.toProduct(): Product {
    val at = product.withdrawnAt
    val reason = product.withdrawnReason
    return Product(
        versions.sortedBy { it.version.number }.map { it.toVersion() },
        if (at == null || reason == null) null else Withdrawal(Instant.ofEpochMilli(at), reason),
    )
}

internal fun Product.toRows() =
    ProductRows(ProductRow(barcode.value, withdrawal?.at?.toEpochMilli(), withdrawal?.reason), versions.map { it.toRows() })
