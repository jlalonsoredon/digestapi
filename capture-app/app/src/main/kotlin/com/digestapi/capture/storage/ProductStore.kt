package com.digestapi.capture.storage

import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.AllergenDoubt
import com.digestapi.capture.domain.Approval
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.NewVersion
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.domain.recover
import com.digestapi.capture.domain.withdraw
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class ProductStore(database: CaptureDatabase, private val photos: PhotoStore) {
    private val dao = database.products()

    /** Productos aprobados, sin contar los retirados. */
    val approvedCount: Flow<Int> = dao.approvedCount()

    /** Todos los aprobados, también los retirados, con sus versiones. */
    val approved: Flow<List<Product>> = dao.approved().map { all -> all.map { it.toProduct() } }

    /** Nulo hasta que se escribe la primera vez. */
    val reviewer: Flow<String?> = dao.reviewer()

    suspend fun rename(alias: String) {
        require(alias.isNotBlank()) { "Falta el alias" }
        dao.rename(ReviewerRow(1, alias.trim()))
    }

    suspend fun versions(barcode: Barcode): List<Version> = dao.versions(barcode.value).map { it.toVersion() }

    val withdrawn: Flow<Set<Barcode>> = dao.withdrawn().map { codes -> codes.map(Barcode::restore).toSet() }

    suspend fun find(barcode: Barcode): Product? = dao.find(barcode.value)?.toProduct()

    /** Nulo si no está. Solo cambia su estado: conserva las versiones y las fotos. */
    suspend fun withdraw(barcode: Barcode, reason: String, at: Instant): Product? = change(barcode) { it.withdraw(reason, at) }

    /** Lo contrario de [withdraw]. */
    suspend fun recover(barcode: Barcode): Product? = change(barcode) { it.recover() }

    private suspend fun change(barcode: Barcode, change: (Product) -> Product): Product? =
        dao.change(barcode.value) { change(it.toProduct()).toRows().product }?.toProduct()

    suspend fun isApproved(barcode: Barcode): Boolean = dao.lastNumber(barcode.value) != null

    suspend fun photoFiles(): Set<String> = dao.photoFiles().toSet()

    /** Abre un borrador para corregir [version], con copias de sus recortes. */
    suspend fun correct(version: Version, at: Instant): Draft = withContext(Dispatchers.IO + NonCancellable) {
        val copies = mutableListOf<String>()
        try {
            version.photos.forEach { copies += photos.copy(it.file) }
            NewVersion.errorFixed(version, copies, at).also { draft ->
                check(dao.addDraft(draft.toRows())) { "Ya hay un borrador de este producto" }
            }
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            copies.forEach { photos.delete(it) }
            throw failure
        }
    }

    /**
     * Aprueba [draft] si sigue siendo lo guardado. Primero se guardan los recortes, luego cambia la base de una vez y al final se
     * borran las fotos enteras: un corte en cualquier punto solo deja ficheros sin usar, que se limpian al abrir la app. [accepted]
     * son los alérgenos de un sinónimo que se aprueban sin marcar, ya confirmado: quedan como mirados.
     */
    suspend fun approve(draft: Draft, reviewer: String, at: Instant, tableVersion: String, accepted: List<AllergenDoubt> = emptyList()): Version =
        withContext(Dispatchers.IO + NonCancellable) {
            check(Approval.missing(draft).isEmpty()) { "Faltan datos para aprobar" }
            val crops = mutableListOf<VersionPhoto>()
            var approved: Version? = null
            try {
                draft.photos.forEach { photo -> crops += photos.saveCrop(photo.file, photo.crop).let { VersionPhoto(it.file, it.sha256) } }
                dao.approve(draft.barcode.value, { number -> accepted.map { it.toRow(draft, number, reviewer, at) } }) { saved, last ->
                    check(saved?.toDraft()?.checkedInOff(draft.offStatus) == draft) { "El borrador ha cambiado" }
                    Approval.approve(draft, crops, last, reviewer, at, tableVersion).also { approved = it }.toRows()
                }
            } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
                crops.forEach { photos.delete(it.file) }
                throw failure
            }
            draft.photos.forEach { photos.delete(it.file) }
            checkNotNull(approved)
        }
}

private fun AllergenDoubt.toRow(draft: Draft, number: Int, reviewer: String, at: Instant) =
    AllergenCheck(draft.barcode, number, allergen, synonym.name, reviewer.trim(), at).toRow()

internal fun Version.toRows(): VersionRows {
    val code = barcode.value
    return VersionRows(
        VersionRow(
            code, number, name, brand, text, reason, reviewer, approvedAt.toEpochMilli(), tableVersion, contains.state, traces.state,
        ),
        items.mapIndexed { index, item -> VersionItemRow(code, number, index + 1, item.level, item.text) },
        contains.allergens.map { VersionAllergenRow(code, number, Place.CONTAINS, it) } +
            traces.allergens.map { VersionAllergenRow(code, number, Place.TRACES, it) },
        photos.mapIndexed { index, photo -> VersionPhotoRow(code, number, index + 1, photo.file, photo.sha256) },
    )
}

internal fun VersionRows.toVersion(): Version {
    fun answer(state: AnswerState, place: Place) = state.toAnswer(allergens.filter { it.place == place }.map { it.allergen }.toSet())
    return Version(
        barcode = Barcode.restore(version.barcode),
        number = version.number,
        name = version.name,
        brand = version.brand,
        text = version.text,
        items = items.sortedBy { it.position }.map { ListItem(it.text, it.level) },
        contains = answer(version.containsState, Place.CONTAINS),
        traces = answer(version.tracesState, Place.TRACES),
        photos = photos.sortedBy { it.position }.map { VersionPhoto(it.file, it.sha256) },
        reason = version.reason,
        reviewer = version.reviewer,
        approvedAt = Instant.ofEpochMilli(version.approvedAt),
        tableVersion = version.tableVersion,
    )
}
