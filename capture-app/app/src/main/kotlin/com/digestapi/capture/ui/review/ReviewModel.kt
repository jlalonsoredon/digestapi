package com.digestapi.capture.ui.review

import com.digestapi.capture.CaptureServices
import com.digestapi.capture.domain.Approval
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.confirmList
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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

    /** Nula hasta que se carga. */
    val table: StateFlow<IngredientTable?> =
        flow { emit(services.loadTable()) }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    /** Alias de quien revisa. Nulo si aún no se ha escrito. */
    val reviewer: StateFlow<String?> = services.products.reviewer.stateIn(scope, SharingStarted.Eagerly, null)

    private val busy = MutableStateFlow(false)
    val approving = busy.asStateFlow()

    init {
        scope.launch {
            ready.join()
            for (task in work) storing(task)
        }
    }

    fun change(barcode: Barcode, change: (Draft) -> Draft) {
        work.trySend { services.drafts.update(barcode, change) }
    }

    /** Confirma [step] solo si lo guardado es lo que se está viendo: una lectura puede llegar en ese momento. */
    fun confirm(seen: Draft, step: Step) {
        work.trySend {
            val table = table.first { it != null }
            var confirmed = false
            services.drafts.update(seen.barcode) { saved ->
                if (!saved.showsTheSame(seen) || Step.entries.take(step.ordinal).any { it !in saved.confirmed }) return@update saved
                confirmed = true
                if (step == Step.LIST) saved.confirmList(checkNotNull(table)) else saved.confirm(step)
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
                val table = checkNotNull(table.first { it != null })
                if (saved != null && alias != null && saved.showsTheSame(seen) && Approval.missing(saved).isEmpty()) {
                    services.products.approve(saved, alias, Instant.now(), table.version)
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
