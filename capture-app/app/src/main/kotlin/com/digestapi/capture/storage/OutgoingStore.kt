package com.digestapi.capture.storage

import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.Problem
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.domain.after
import com.digestapi.capture.domain.retried
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Una versión y las dudas que se dieron por buenas al aprobarla. */
data class VersionContent(val version: Version, val accepted: List<AllergenCheck>)

/** La cola de envíos. Los cambios los apuntan los otros almacenes, en la misma operación en que los guardan. */
class OutgoingStore(database: CaptureDatabase) {
    private val dao = database.outgoing()
    private val products = database.products()
    private val synonyms = database.synonyms()

    val changes: Flow<List<OutgoingChange>> = dao.queue().map { rows -> rows.map { it.toOutgoing() } }

    val wifiOnly: Flow<Boolean> = dao.wifiOnly().map { it ?: false }

    suspend fun setWifiOnly(wifiOnly: Boolean) = dao.save(SettingsRow(1, wifiOnly))

    suspend fun version(barcode: Barcode, number: Int): VersionContent? {
        val version = products.versions(barcode.value).map { it.toVersion() }.find { it.number == number } ?: return null
        return VersionContent(version, synonyms.savedChecks().map { it.toCheck() }.filter { it.acceptedWith(version) })
    }

    /** Apunta lo que pasó al enviarlo. Si ya no está en la cola, no hace nada. */
    suspend fun finish(id: String, result: SendResult, at: Instant) = dao.finish(id) { row -> row.toOutgoing().after(result, at)?.let(row::with) }

    /** Vuelve a intentar lo rechazado y lo que falló. Los conflictos siguen igual. */
    suspend fun retry() = dao.changeAll { row -> row.with(row.toOutgoing().retried()) }
}

/** Se confirmó en el mismo momento de aprobar. */
private fun AllergenCheck.acceptedWith(approved: Version) = barcode == approved.barcode && version == approved.number && at == approved.approvedAt

internal fun Change.toRow(): OutgoingRow {
    val id = UUID.randomUUID().toString()
    return when (this) {
        is Change.VersionAdded -> OutgoingRow(0, id, ChangeType.VERSION, barcode.value, number = number)
        is Change.Withdrawn ->
            OutgoingRow(0, id, ChangeType.WITHDRAWAL, barcode.value, text = withdrawal.reason, at = withdrawal.at.toEpochMilli())
        is Change.Recovered -> OutgoingRow(0, id, ChangeType.RECOVERY, barcode.value)
        is Change.SynonymSaved -> OutgoingRow(
            0, id, ChangeType.SYNONYM, synonym.name, text = synonym.originalName, ingredientId = synonym.ingredientId,
            at = synonym.createdAt.toEpochMilli(),
        )
        is Change.SynonymUndone -> OutgoingRow(0, id, ChangeType.UNDO_SYNONYM, name)
        is Change.Checked -> with(check) {
            OutgoingRow(
                0, id, ChangeType.CHECK, barcode.value, number = version, allergen = allergen, synonym = synonym, reviewer = reviewer,
                at = at.toEpochMilli(),
            )
        }
    }
}

internal fun OutgoingRow.toOutgoing(): OutgoingChange {
    val found = problem
    return OutgoingChange(
        changeId, position, toChange(), state,
        if (found == null) null else Problem(found, problemDetail.orEmpty(), Instant.ofEpochMilli(problemAt ?: 0)),
    )
}

private fun OutgoingRow.toChange(): Change {
    fun time() = Instant.ofEpochMilli(checkNotNull(at))
    return when (type) {
        ChangeType.VERSION -> Change.VersionAdded(Barcode.restore(subject), checkNotNull(number))
        ChangeType.WITHDRAWAL -> Change.Withdrawn(Barcode.restore(subject), Withdrawal(time(), checkNotNull(text)))
        ChangeType.RECOVERY -> Change.Recovered(Barcode.restore(subject))
        ChangeType.SYNONYM -> Change.SynonymSaved(Synonym(checkNotNull(text), checkNotNull(ingredientId), time()))
        ChangeType.UNDO_SYNONYM -> Change.SynonymUndone(subject)
        ChangeType.CHECK -> Change.Checked(
            AllergenCheck(
                Barcode.restore(subject), checkNotNull(number), checkNotNull(allergen), checkNotNull(synonym), checkNotNull(reviewer), time(),
            ),
        )
    }
}

private fun OutgoingRow.with(change: OutgoingChange) = copy(
    state = change.state, problem = change.problem?.kind, problemDetail = change.problem?.detail, problemAt = change.problem?.at?.toEpochMilli(),
)
