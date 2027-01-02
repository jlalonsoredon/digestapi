package com.digestapi.capture.domain

import java.time.Instant

/** Algo hecho en el móvil que el servidor tiene que saber. */
sealed interface Change {
    /** Producto y sinónimo a los que se refiere: los demás cambios suyos tienen que esperar a este. */
    val subjects: Set<String>

    sealed interface OfProduct : Change {
        val barcode: Barcode
        override val subjects get() = setOf(barcode.value)
    }

    /** La versión se lee al enviarla, porque no cambia. */
    data class VersionAdded(override val barcode: Barcode, val number: Int) : OfProduct
    data class Withdrawn(override val barcode: Barcode, val withdrawal: Withdrawal) : OfProduct
    data class Recovered(override val barcode: Barcode) : OfProduct

    data class SynonymSaved(val synonym: Synonym) : Change {
        override val subjects get() = setOf(nameSubject(synonym.name))
    }

    /** [name] es la forma con la que se compara. */
    data class SynonymUndone(val name: String) : Change {
        override val subjects get() = setOf(nameSubject(name))
    }

    data class Checked(val check: AllergenCheck) : Change {
        override val subjects get() = setOf(check.barcode.value, nameSubject(check.synonym))
    }
}

private fun nameSubject(name: String) = "«$name»"

/** Solo los pendientes se envían. Los demás esperan a que el usuario haga algo. */
enum class ChangeState { PENDING, REJECTED, CONFLICT }

enum class ProblemKind { NO_ADDRESS, NETWORK, SERVER, TOO_MANY, PHOTO_MISSING, NEWER_VERSION, WITHDRAWN, SYNONYM_TAKEN, REJECTED }

/** Por qué no se envió la última vez. Nunca lleva la clave. */
data class Problem(val kind: ProblemKind, val detail: String, val at: Instant)

/** [id] es siempre el mismo al repetirlo: así el servidor no lo aplica dos veces. */
data class OutgoingChange(
    val id: String,
    val position: Long,
    val change: Change,
    val state: ChangeState = ChangeState.PENDING,
    val problem: Problem? = null,
)

/** Lo que pasó al enviar un cambio. */
sealed interface SendResult {
    data object Applied : SendResult
    data class NewerVersion(val number: Int) : SendResult
    data object ServerWithdrawn : SendResult
    data class SynonymTaken(val ingredientId: String) : SendResult
    data class Rejected(val reason: String) : SendResult

    /** El servidor no acepta la clave: se para todo hasta que haya otra. */
    data object KeyRefused : SendResult

    /** Se reintenta solo. */
    data class Failed(val kind: ProblemKind) : SendResult
}

/** El primero que se puede enviar: ninguno anterior de su producto o su sinónimo está parado ni ha fallado en esta vuelta. */
fun List<OutgoingChange>.next(failed: Set<String> = emptySet()): OutgoingChange? {
    val blocked = mutableSetOf<String>()
    return sortedBy { it.position }.firstOrNull { item ->
        val subjects = item.change.subjects
        val ready = item.state == ChangeState.PENDING && item.id !in failed && subjects.none { it in blocked }
        if (!ready) blocked += subjects
        ready
    }
}

/** Cómo queda en la cola, o nulo si ya no hace falta. */
fun OutgoingChange.after(result: SendResult, at: Instant): OutgoingChange? {
    fun stopped(state: ChangeState, kind: ProblemKind, detail: String = "") = copy(state = state, problem = Problem(kind, detail, at))
    return when (result) {
        SendResult.Applied -> null
        SendResult.KeyRefused -> this
        is SendResult.NewerVersion -> stopped(ChangeState.CONFLICT, ProblemKind.NEWER_VERSION, "${result.number}")
        SendResult.ServerWithdrawn -> stopped(ChangeState.CONFLICT, ProblemKind.WITHDRAWN)
        is SendResult.SynonymTaken -> stopped(ChangeState.CONFLICT, ProblemKind.SYNONYM_TAKEN, result.ingredientId)
        is SendResult.Rejected -> stopped(ChangeState.REJECTED, ProblemKind.REJECTED, result.reason)
        is SendResult.Failed -> stopped(ChangeState.PENDING, result.kind)
    }
}

/** Para volver a intentarlo ya. Un conflicto lo tiene que resolver el usuario. */
fun OutgoingChange.retried(): OutgoingChange = if (state == ChangeState.CONFLICT) this else copy(state = ChangeState.PENDING, problem = null)
