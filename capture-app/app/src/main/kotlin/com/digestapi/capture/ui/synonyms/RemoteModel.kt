package com.digestapi.capture.ui.synonyms

import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.KeyState
import com.digestapi.capture.sync.Reply
import com.digestapi.capture.sync.TableSync
import com.digestapi.capture.ui.Screen
import com.digestapi.capture.ui.repeated.BaseModel
import com.digestapi.capture.ui.review.ReviewModel
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Pone al día la tabla, los sinónimos y los productos por revisar que solo están en la base. */
class RemoteModel(
    private val services: CaptureServices,
    private val scope: CoroutineScope,
    private val current: MutableStateFlow<Screen>,
    private val review: ReviewModel,
    private val base: BaseModel,
    private val synonyms: SynonymModel,
) {
    private val sync = services.sync
    private val tables = TableSync(sync.server, sync.keys, sync.table, services.synonyms)
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private val found = MutableStateFlow<List<RemoteDoubt>>(emptyList())
    private var askedTable: Instant? = null

    /** Los que también están en el móvil salen ya como suyos. */
    val doubts: StateFlow<List<RemoteDoubt>> = combine(found, services.products.approved) { found, products ->
        val here = products.map { it.barcode }.toSet()
        found.filter { it.barcode !in here }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch {
            sync.keys.read()
            val sent = combine(sync.outgoing.changes, sync.keys.state) { changes, key -> changes.isEmpty() to (key is KeyState.Saved && !key.refused) }
            combine(sync.connection, sent) { connection, state -> (connection != Connection.NONE) to state }.distinctUntilChanged()
                .collect { (online, _) -> if (online) refresh() }
        }
        scope.launch { for (ignored in wanted) update() }
    }

    /** Al abrir la app, al volver la conexión, al poner la clave y cuando ya se ha enviado todo. */
    fun refresh() {
        wanted.trySend(Unit)
    }

    private suspend fun update() {
        updateTable()
        // Sin los sinónimos al día, aquí no se vería por qué están en duda.
        val synonyms = tables.synonyms() ?: return
        val done = Job()
        // En la cola de la revisión: cambia los mismos borradores.
        review.enqueue {
            try {
                tables.follow(synonyms, review.loadedTable().table)
            } finally {
                done.complete()
            }
        }
        done.join()
        val key = sync.keys.read() ?: return
        (sync.server.doubts(key) as? Reply.Ok)?.let { found.value = it.value }
    }

    /** Como mucho una vez por hora: el servidor limita las descargas. */
    private suspend fun updateTable() {
        val now = Instant.now()
        if (askedTable?.let { Duration.between(it, now) < BETWEEN } == true) return
        val download = tables.download(review.loadedTable())
        askedTable = now
        if (download != null) review.changeTable { tables.use(it.table, download) }
    }

    /** Trae el producto al móvil, con sus fotos, y abre su duda. */
    fun open(doubt: RemoteDoubt) {
        val from = current.value
        val shown = Screen.BringingDoubt(doubt)
        scope.launch {
            // Con un borrador suyo a medias, primero hay que decidir qué se hace con él.
            if (services.drafts.find(doubt.barcode) != null) {
                base.openDraft(doubt.barcode)
            } else if (current.compareAndSet(from, shown)) {
                bring(shown)
            }
        }
    }

    fun retry() {
        val from = current.value as? Screen.BringingDoubt ?: return
        val shown = from.copy(failed = false)
        if (from.failed && current.compareAndSet(from, shown)) scope.launch { bring(shown) }
    }

    private suspend fun bring(shown: Screen.BringingDoubt) {
        val product = services.products.find(shown.doubt.barcode) ?: base.bring(shown.doubt.barcode)
        val next = when {
            product == null -> shown.copy(failed = true)
            isDoubtful(shown.doubt.barcode) -> Screen.Doubt(shown.doubt.barcode)
            else -> Screen.Known(product)
        }
        current.compareAndSet(shown, next)
    }

    private suspend fun isDoubtful(barcode: Barcode) =
        withTimeoutOrNull(WAIT) { synonyms.doubtful.first { products -> products.orEmpty().any { it.version.barcode == barcode } } } != null

    private companion object {
        val BETWEEN: Duration = Duration.ofHours(1)
        const val WAIT = 3_000L
    }
}
