package com.digestapi.capture.ui.repeated

import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.BaseStatus
import com.digestapi.capture.domain.Conflict
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Resolution
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.ui.NewDraft
import com.digestapi.capture.ui.Screen
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** El borrador se hizo sin saber que el producto ya estaba en la base, y falta decidir qué se hace con él. */
val Draft.alreadyInBase get() = baseVersion == null && baseStatus == BaseStatus.PRESENT

/** Guarda y, si no se puede, avisa y devuelve nulo. */
interface Storing {
    suspend operator fun <T> invoke(work: suspend () -> T): T?
}

/** Lo que se decide con lo que tiene el servidor: al escanear, con un borrador que ya estaba y en un conflicto al enviar. */
class BaseModel(
    private val services: CaptureServices,
    private val scope: CoroutineScope,
    private val current: MutableStateFlow<Screen>,
    private val cleaning: Job,
    private val storing: Storing,
) {
    private val sync = services.sync
    private var checking: Job? = null

    init {
        scope.launch {
            sync.keys.read()
            combine(sync.connection, sync.keys.state) { connection, key -> connection != Connection.NONE && key is KeyState.Saved && !key.refused }
                .distinctUntilChanged().collect { if (it) checkPending() }
        }
    }

    /** Nulo si no hay una clave que valga: no se puede saber, ni ahora ni insistiendo. */
    suspend fun lookup(barcode: Barcode): Reply<ServerProduct?>? {
        val key = sync.keys.read() ?: return null
        return sync.server.lookup(key, barcode).also { if (it == Reply.KeyRefused) sync.keys.refuse(key) }
    }

    /** Mira en la base los borradores sin comprobar. Lo que falla se queda como está hasta la próxima vez. */
    fun checkPending() {
        if (checking?.isActive == true) return
        checking = scope.launch {
            cleaning.join()
            val tried = mutableSetOf<Barcode>()
            while (true) {
                val next = services.drafts.drafts.first()
                    .firstOrNull { it.baseVersion == null && it.baseStatus == BaseStatus.UNCHECKED && it.barcode !in tried } ?: break
                tried += next.barcode
                val reply = lookup(next.barcode) as? Reply.Ok ?: break
                storing { services.drafts.update(next.barcode) { it.checkedInBase(reply.status) } } ?: break
            }
        }
    }

    fun labelChanged() = bring { product, shown ->
        Screen.TakePhoto(shown.barcode, fromDraft = false, start = NewDraft(shown.off, BaseStatus.PRESENT, product.versions.last()))
    }

    fun fixError() = bring { product, shown ->
        cleaning.join()
        storing { services.products.correct(product.versions.last(), Instant.now()) }?.let { Screen.Review(shown.barcode) }
    }

    fun recover() = bring { product, shown ->
        storing { services.products.recover(shown.barcode) ?: product }?.let { Screen.Known(it) }
    }

    /** Trae el producto al móvil y sigue. Hasta aquí no se había guardado nada. */
    private fun bring(next: suspend (Product, Screen.InBase) -> Screen?) {
        val from = current.value as? Screen.InBase ?: return
        if (from.working) return
        val waiting = from.copy(working = true, failed = false)
        current.value = waiting
        scope.launch {
            val product = adopt(from.found) { it.keepServer() }
            current.compareAndSet(waiting, if (product == null) from.copy(failed = true) else next(product, from) ?: from)
        }
    }

    /** Abre la revisión de un borrador o, si ya estaba en la base, la pregunta de qué hacer con él. */
    fun openDraft(barcode: Barcode) {
        val from = current.value
        scope.launch {
            val draft = services.drafts.find(barcode)
            if (draft == null || !draft.alreadyInBase) {
                current.compareAndSet(from, Screen.Review(barcode))
            } else {
                val shown = Screen.DraftInBase(barcode)
                if (current.compareAndSet(from, shown)) compare(shown)
            }
        }
    }

    fun keepDraft(reason: Reason) {
        val from = current.value as? Screen.DraftInBase ?: return
        val found = from.found ?: return
        if (from.working) return
        val waiting = from.copy(working = true, failed = false)
        current.value = waiting
        scope.launch {
            val product = adopt(found, reason) { it.keepServer() }
            current.compareAndSet(waiting, if (product == null) from.copy(failed = true) else Screen.Review(from.barcode))
        }
    }

    fun openConflict(barcode: Barcode) {
        val shown = Screen.InConflict(barcode)
        current.value = shown
        compare(shown)
    }

    /** Vuelve a preguntar al servidor. */
    fun retry() {
        when (val from = current.value) {
            is Screen.DraftInBase -> from.copy(working = true, failed = false).let {
                if (!from.working && current.compareAndSet(from, it)) compare(it)
            }
            is Screen.InConflict -> from.copy(working = true, failed = false).let {
                if (!from.working && current.compareAndSet(from, it)) compare(it)
            }
            else -> Unit
        }
    }

    private fun compare(shown: Screen.DraftInBase) = scope.launch {
        val reply = lookup(shown.barcode)
        if (reply is Reply.Ok && reply.value == null) {
            val updated = storing { services.drafts.update(shown.barcode) { it.checkedInBase(BaseStatus.ABSENT) } }
            current.compareAndSet(shown, if (updated == null) Screen.Home else Screen.Review(shown.barcode))
        } else {
            val found = (reply as? Reply.Ok)?.value
            current.compareAndSet(shown, shown.copy(found = found, working = false, failed = found == null))
        }
    }

    private fun compare(shown: Screen.InConflict) = scope.launch {
        val found = (lookup(shown.barcode) as? Reply.Ok)?.value
        current.compareAndSet(shown, shown.copy(found = found, working = false, failed = found == null))
    }

    fun sendMine(reason: Reason) = resolve { it.sendAsNew(reason) }

    fun keepServer() = resolve { it.keepServer() }

    private fun resolve(how: (Conflict) -> Resolution) {
        val from = current.value as? Screen.InConflict ?: return
        val found = from.found ?: return
        if (from.working) return
        val waiting = from.copy(working = true, failed = false)
        current.value = waiting
        scope.launch {
            val product = adopt(found, resolve = how)
            current.compareAndSet(waiting, if (product == null) from.copy(failed = true) else Screen.Outgoing)
        }
    }

    /** Trae un producto que no está en el móvil. Nulo si no se ha podido. */
    suspend fun bring(barcode: Barcode): Product? = (lookup(barcode) as? Reply.Ok)?.value?.let { found -> adopt(found) { it.keepServer() } }

    /** Nulo si no se ha podido traer entero. Entonces no ha cambiado nada. */
    private suspend fun adopt(found: ServerProduct, reason: Reason? = null, resolve: (Conflict) -> Resolution): Product? {
        cleaning.join()
        val key = sync.keys.read() ?: return null
        var unreachable = false
        return storing {
            try {
                services.products.adopt(
                    found,
                    fetch = { sha256 ->
                        when (val reply = sync.server.photo(key, sha256)) {
                            is Reply.Ok -> reply.value
                            else -> {
                                unreachable = true
                                throw IOException("Falta una foto")
                            }
                        }
                    },
                    reason,
                    resolve,
                )
            } catch (failure: IOException) {
                // Que no llegue una foto se dice en la pantalla; no poder guardar, con el aviso de siempre.
                if (unreachable) null else throw failure
            }
        }
    }
}

/** Lo que se sabe de la base tras preguntar. */
val Reply<ServerProduct?>?.status
    get() = when {
        this !is Reply.Ok -> BaseStatus.UNCHECKED
        value == null -> BaseStatus.ABSENT
        else -> BaseStatus.PRESENT
    }
