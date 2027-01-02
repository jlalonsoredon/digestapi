package com.digestapi.capture.sync

import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.storage.VersionContent

/** Respuesta del servidor a una consulta. */
sealed interface Reply<out T> {
    data class Ok<T>(val value: T) : Reply<T>

    /** No existe, o se ha anulado. */
    data object KeyRefused : Reply<Nothing>

    /** Es la clave de consulta, que no sirve para la app. */
    data object WrongKeyType : Reply<Nothing>
    data class Failed(val kind: ProblemKind) : Reply<Nothing>
}

interface Server {
    suspend fun checkKey(key: ServerKey): Reply<Unit>

    /** Nulo si no está. Contesta en pocos segundos o falla, porque alguien espera delante. */
    suspend fun lookup(key: ServerKey, barcode: Barcode): Reply<ServerProduct?>

    suspend fun photo(key: ServerKey, sha256: String): Reply<ByteArray>

    /** La tabla de ingredientes, que es pública. Nula si sigue siendo la de [etag]. */
    suspend fun table(etag: String?): Reply<TableDownload?>

    /** Todos los sinónimos de la base. */
    suspend fun synonyms(key: ServerKey): Reply<List<Synonym>>

    /** Todos los productos por revisar. */
    suspend fun doubts(key: ServerKey): Reply<List<RemoteDoubt>>

    /** [content] es lo que lleva una versión. [photo] da el contenido de una foto y solo se usa si el servidor no la tiene. */
    suspend fun send(key: ServerKey, item: OutgoingChange, content: VersionContent?, photo: (VersionPhoto) -> ByteArray): SendResult
}

/** Si al compilar no se puso la dirección. Lo aprobado queda en espera. */
object NoServer : Server {
    override suspend fun checkKey(key: ServerKey) = Reply.Failed(ProblemKind.NO_ADDRESS)
    override suspend fun lookup(key: ServerKey, barcode: Barcode) = Reply.Failed(ProblemKind.NO_ADDRESS)
    override suspend fun photo(key: ServerKey, sha256: String) = Reply.Failed(ProblemKind.NO_ADDRESS)
    override suspend fun table(etag: String?) = Reply.Failed(ProblemKind.NO_ADDRESS)
    override suspend fun synonyms(key: ServerKey) = Reply.Failed(ProblemKind.NO_ADDRESS)
    override suspend fun doubts(key: ServerKey) = Reply.Failed(ProblemKind.NO_ADDRESS)
    override suspend fun send(key: ServerKey, item: OutgoingChange, content: VersionContent?, photo: (VersionPhoto) -> ByteArray) =
        SendResult.Failed(ProblemKind.NO_ADDRESS)
}
