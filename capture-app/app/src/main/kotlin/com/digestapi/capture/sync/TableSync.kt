package com.digestapi.capture.sync

import android.util.AtomicFile
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.storage.SynonymStatus
import com.digestapi.capture.storage.SynonymStore
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** La tabla que llega del servidor, ya comprobada. */
data class TableDownload(val tsv: String, val etag: String?)

/** La tabla en uso, sin sinónimos. Sin fecha es la que va dentro de la app. */
class LoadedTable(val table: IngredientTable, val etag: String? = null, val updatedAt: Instant? = null)

/** La última tabla descargada, para usarla sin conexión. */
class TableFile(path: File) {
    private val file = AtomicFile(path)

    /** Nula si no hay o está dañada. */
    suspend fun read(): LoadedTable? = withContext(Dispatchers.IO) {
        try {
            val lines = file.readFully().toString(Charsets.UTF_8).split('\n', limit = 2)
            val header = lines.first().split('\t')
            if (lines.size != 2 || header.size != 3 || !lines[1].endsWith(END)) return@withContext null
            LoadedTable(IngredientTable.parse(lines[1].removeSuffix(END)), header[1].ifEmpty { null }, Instant.ofEpochMilli(header[2].toLong()))
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    suspend fun write(found: TableDownload, at: Instant) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write("#server\t${found.etag.orEmpty()}\t${at.toEpochMilli()}\n${found.tsv}$END".toByteArray())
            file.finishWrite(out)
        } catch (failure: IOException) {
            file.failWrite(out)
            throw failure
        }
    }

    private companion object {
        const val END = "\n#end"
    }
}

/** Trae del servidor la tabla de ingredientes y los sinónimos. */
class TableSync(
    private val server: Server,
    private val keys: KeyVault,
    private val file: TableFile,
    private val store: SynonymStore,
    private val now: () -> Instant = Instant::now,
) {
    /** Nula si no hay otra o no se ha podido traer. */
    suspend fun download(current: LoadedTable): TableDownload? = (server.table(current.etag) as? Reply.Ok)?.value

    /** Cambia [old] por [found]. Los borradores van primero: si se corta a medias, sobra una revisión, pero no falta. */
    suspend fun use(old: IngredientTable, found: TableDownload): LoadedTable {
        val table = withContext(Dispatchers.Default) { IngredientTable.parse(found.tsv) }
        val at = now()
        store.changeTable(old, table)
        file.write(found, at)
        return LoadedTable(table, found.etag, at)
    }

    /** Los sinónimos que tiene ahora el servidor. Nulo si no se ha podido preguntar. */
    suspend fun synonyms(): FoundSynonyms? {
        val key = keys.read() ?: return null
        val before = store.status()
        val reply = server.synonyms(key)
        if (reply == Reply.KeyRefused) keys.refuse(key)
        return (reply as? Reply.Ok)?.let { FoundSynonyms(it.value, before) }
    }

    /** Deja los sinónimos como en el servidor, salvo lo que haya cambiado o falte por enviar aquí. */
    suspend fun follow(found: FoundSynonyms, table: IngredientTable) = store.follow(found.synonyms, found.before, table)
}

/** [before] es lo que había aquí antes de preguntar. */
class FoundSynonyms internal constructor(internal val synonyms: List<Synonym>, internal val before: SynonymStatus)
