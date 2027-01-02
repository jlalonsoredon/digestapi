package com.digestapi.capture.sync

import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.next
import com.digestapi.capture.storage.OutgoingStore
import com.digestapi.capture.storage.PhotoStore
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Vacía la cola, en orden y de uno en uno. */
class Sender(
    private val outgoing: OutgoingStore,
    private val keys: KeyVault,
    private val server: Server,
    private val photos: PhotoStore,
    private val now: () -> Instant = Instant::now,
) {
    private val sending = Mutex()

    /** Falso si ha quedado algo que hay que reintentar solo. */
    suspend fun run(): Boolean = sending.withLock {
        val failed = mutableSetOf<String>()
        while (true) {
            val item = outgoing.changes.first().next(failed) ?: break
            // Se lee en cada vuelta: puede cambiar mientras se envía.
            val key = keys.read() ?: return@withLock true
            val content = (item.change as? Change.VersionAdded)?.let { outgoing.version(it.barcode, it.number) }
            val result = server.send(key, item, content) { photos.file(it.file).readBytes() }
            if (result == SendResult.KeyRefused) {
                keys.refuse(key)
                return@withLock true
            }
            outgoing.finish(item.id, result, now())
            if (result is SendResult.Failed) {
                failed += item.id
                // Con los demás pasaría lo mismo.
                if (result.kind == ProblemKind.NETWORK || result.kind == ProblemKind.TOO_MANY) break
            }
        }
        failed.isEmpty()
    }
}

/**
 * Llama a [start], con el ajuste de wifi, cuando hay algo nuevo que enviar, se pone una clave o cambia el ajuste. Que la cola se vacíe no
 * cuenta: volver a empezar cortaría el envío en marcha.
 */
suspend fun watchQueue(outgoing: OutgoingStore, keys: KeyVault, start: (wifiOnly: Boolean) -> Unit) {
    keys.read()
    val newest: Flow<Long> = outgoing.changes.runningFold(0L) { last, changes -> maxOf(last, changes.maxOfOrNull { it.position } ?: 0) }
    combine(newest, keys.state, outgoing.wifiOnly) { position, key, wifiOnly -> Triple(position, (key as? KeyState.Saved)?.takeIf { !it.refused }, wifiOnly) }
        .distinctUntilChanged()
        .collect { (position, key, wifiOnly) -> if (position > 0 && key != null) start(wifiOnly) }
}
