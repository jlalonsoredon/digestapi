package com.digestapi.capture.ui.review

import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Approval
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.domain.doubts
import com.digestapi.capture.sync.LoadedTable
import com.digestapi.capture.ui.Screen
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Cambios de la revisión, guardados de uno en uno y en el orden en que se hacen. */
class ReviewModel(
    private val services: CaptureServices,
    scope: CoroutineScope,
    ready: Job,
    private val storing: suspend (suspend () -> Unit) -> Unit,
    private val go: (Barcode, Screen) -> Unit,
) {
    private val work = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val loaded = MutableStateFlow<LoadedTable?>(null)

    /** Cuándo se descargó la tabla. Nula si es la que va dentro de la app. */
    val tableDate: StateFlow<Instant?> = loaded.map { it?.updatedAt }.stateIn(scope, SharingStarted.Eagerly, null)

    /** La tabla con los sinónimos guardados. Nula hasta que se carga. */
    val table: StateFlow<IngredientTable?> = loaded.filterNotNull().combine(services.synonyms.synonyms) { found, synonyms -> found.table.withSynonyms(synonyms) }
        .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    /** La que hay, sin sinónimos. */
    internal suspend fun loadedTable(): LoadedTable = loaded.filterNotNull().first()

    /** Cambia la tabla sin cruzarse con la revisión. [change] recibe la que hay en ese momento. */
    internal fun changeTable(change: suspend (LoadedTable) -> LoadedTable) = enqueue { loaded.value = change(loadedTable()) }

    /** Con los sinónimos guardados en este momento, aunque [table] todavía no los tenga. */
    internal suspend fun currentTable(): IngredientTable = loadedTable().table.withSynonyms(services.synonyms.synonyms.first())

    /** Alias de quien revisa. Nulo si aún no se ha escrito. */
    val reviewer: StateFlow<String?> = services.products.reviewer.stateIn(scope, SharingStarted.Eagerly, null)

    /** Productos retirados: aprobar un borrador suyo los recupera. */
    val withdrawn: StateFlow<Set<Barcode>> = services.products.withdrawn.stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val busy = MutableStateFlow(false)
    val approving = busy.asStateFlow()

    init {
        scope.launch(Dispatchers.Default) { loaded.value = services.sync.table.read() ?: LoadedTable(services.loadTable()) }
        scope.launch {
            ready.join()
            for (task in work) storing(task)
        }
    }

    /** Otro cambio que no debe cruzarse con los de la revisión. */
    internal fun enqueue(task: suspend () -> Unit) {
        work.trySend(task)
    }

    fun change(barcode: Barcode, change: (Draft) -> Draft) {
        work.trySend { services.drafts.update(barcode, change) }
    }

    /** Confirma [step] solo si lo guardado es lo que se está viendo: una lectura puede llegar en ese momento. */
    fun confirm(seen: Draft, step: Step) {
        work.trySend {
            val table = currentTable()
            var confirmed = false
            services.drafts.update(seen.barcode) { saved ->
                if (!saved.showsTheSame(seen) || Step.entries.take(step.ordinal).any { it !in saved.confirmed }) return@update saved
                confirmed = true
                if (step == Step.LIST) saved.confirmList(table) else saved.confirm(step)
            }
            if (confirmed) go(seen.barcode, Screen.Review(seen.barcode))
        }
    }

    fun rename(alias: String) {
        if (alias.isNotBlank()) work.trySend { services.products.rename(alias) }
    }

    fun approve(seen: Draft) {
        if (busy.value) return
        busy.value = true
        work.trySend {
            try {
                val saved = services.drafts.find(seen.barcode)
                val alias = services.products.reviewer.first()
                val table = currentTable()
                if (saved != null && alias != null && saved.showsTheSame(seen) && Approval.missing(saved).isEmpty()) {
                    services.products.approve(saved, alias, Instant.now(), table.version, saved.doubts(table))
                    go(seen.barcode, Screen.Home)
                }
            } finally {
                busy.value = false
            }
        }
    }

    private fun Draft.showsTheSame(seen: Draft) = text == seen.text && items == seen.items && contains == seen.contains &&
        traces == seen.traces && name == seen.name && brand == seen.brand
}
