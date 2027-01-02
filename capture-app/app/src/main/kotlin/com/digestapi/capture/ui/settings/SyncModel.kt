package com.digestapi.capture.ui.settings

import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.ChangeState
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Version
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.sync.ServerKey
import com.digestapi.capture.sync.watchQueue
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lo que falta por enviar y cuántos productos están ya enteros en el servidor. */
data class Queue(val changes: List<OutgoingChange>, val products: List<Product>) {
    val sent: Int = changes.mapNotNull { (it.change as? Change.OfProduct)?.barcode }.toSet().let { waiting -> products.count { it.barcode !in waiting } }
    /** La última versión de un producto que no ha llegado al servidor. */
    fun unsent(barcode: Barcode): Version? {
        val numbers = changes.mapNotNull { it.change as? Change.VersionAdded }.filter { it.barcode == barcode }.map { it.number }
        return products.find { it.barcode == barcode }?.versions?.lastOrNull { it.number in numbers }
    }

    val toDecide get() = changes.filter { it.state == ChangeState.CONFLICT }
    val failed get() = changes.filter { it.state == ChangeState.REJECTED || (it.state == ChangeState.PENDING && it.problem != null) }
    val waiting get() = changes.filter { it.state == ChangeState.PENDING && it.problem == null }
}

/** Qué pasó con la clave escrita. */
sealed interface KeyCheck {
    data object Idle : KeyCheck
    data object Checking : KeyCheck
    data object Saved : KeyCheck
    data object NotAKey : KeyCheck
    data object Refused : KeyCheck
    data object WrongType : KeyCheck
    data class Failed(val kind: ProblemKind) : KeyCheck
}

/** Clave, ajustes y estado de los envíos. */
class SyncModel(private val services: CaptureServices, private val scope: CoroutineScope, private val storing: suspend (suspend () -> Unit) -> Unit) {
    private val sync = services.sync

    val key: StateFlow<KeyState> = sync.keys.state
    val wifiOnly: StateFlow<Boolean> = sync.outgoing.wifiOnly.stateIn(scope, SharingStarted.Eagerly, false)
    val connection: StateFlow<Connection?> = sync.connection.stateIn(scope, SharingStarted.Eagerly, null)

    /** Nula hasta que se lee. */
    val queue: StateFlow<Queue?> = combine(sync.outgoing.changes, services.products.approved, ::Queue).stateIn(scope, SharingStarted.Eagerly, null)

    private val checked = MutableStateFlow<KeyCheck>(KeyCheck.Idle)
    val check = checked.asStateFlow()

    init {
        scope.launch { watchQueue(sync.outgoing, sync.keys, sync.schedule) }
    }

    fun resetCheck() {
        if (checked.value != KeyCheck.Checking) checked.value = KeyCheck.Idle
    }

    /** La clave anterior no se toca hasta que el servidor acepta la nueva. */
    fun saveKey(text: String) {
        if (checked.value == KeyCheck.Checking) return
        val written = ServerKey.parse(text)
        if (written == null) {
            checked.value = KeyCheck.NotAKey
            return
        }
        checked.value = KeyCheck.Checking
        scope.launch {
            val reply = sync.server.checkKey(written)
            var result: KeyCheck = when (reply) {
                is Reply.Ok -> KeyCheck.Idle
                Reply.KeyRefused -> KeyCheck.Refused
                Reply.WrongKeyType -> KeyCheck.WrongType
                is Reply.Failed -> KeyCheck.Failed(reply.kind)
            }
            if (reply is Reply.Ok) {
                storing {
                    sync.keys.save(written, Instant.now())
                    checked.value = KeyCheck.Saved
                }
                // Si no se ha podido guardar, ya se ha avisado de otra forma.
                if (checked.value == KeyCheck.Saved) return@launch
                result = KeyCheck.Idle
            }
            checked.value = result
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) = scope.launch { storing { sync.outgoing.setWifiOnly(wifiOnly) } }

    /** El servidor tiene ese nombre como otro ingrediente y el usuario prefiere el de aquí. */
    fun sendMySynonym(name: String) = scope.launch { storing { services.synonyms.sendMine(name) } }

    fun keepServerSynonym(name: String, ingredientId: String, table: IngredientTable) =
        scope.launch { storing { services.synonyms.keepServer(name, ingredientId, table) } }

    fun retry() = scope.launch {
        storing {
            sync.outgoing.retry()
            sync.schedule(wifiOnly.value)
        }
    }
}
