package com.digestapi.capture.storage

import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.Step
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DraftStore(database: CaptureDatabase) {
    private val dao = database.drafts()

    /** Los más recientes, primero. */
    val drafts: Flow<List<Draft>> = dao.all().map { all -> all.map { it.toDraft() } }

    suspend fun find(barcode: Barcode): Draft? = dao.find(barcode.value)?.toDraft()

    /** Guarda todo o nada. */
    suspend fun save(draft: Draft) = dao.replace(draft.toRows())

    /** Cambia lo último guardado, para que una lectura y una corrección a la vez no se pisen. */
    suspend fun update(barcode: Barcode, change: (Draft) -> Draft): Draft? =
        dao.change(barcode.value) { change(it.toDraft()).toRows() }?.toDraft()

    /** Devuelve lo que había. Sus fotos las borra quien llama, después: un corte solo deja ficheros sin usar. */
    suspend fun delete(barcode: Barcode): Draft? = dao.take(barcode.value)?.toDraft()

    suspend fun photoFiles(): Set<String> = dao.photoFiles().toSet()
}

internal fun DraftRows.toDraft(): Draft {
    fun answer(state: AnswerState?, place: Place) =
        state?.toAnswer(allergens.filter { it.place == place }.map { it.allergen }.toSet())
    val confirmed = with(draft) {
        listOf(
            Step.TEXT to textConfirmed, Step.LIST to itemsConfirmed, Step.CONTAINS to containsConfirmed, Step.TRACES to tracesConfirmed,
        )
    }.filter { it.second }.map { it.first }.toSet()
    return Draft.restore(
        barcode = Barcode.restore(draft.barcode),
        createdAt = Instant.ofEpochMilli(draft.createdAt),
        reason = draft.reason,
        baseVersion = draft.baseVersion,
        photos = photos.sortedBy { it.position }.map {
            DraftPhoto(it.file, CropArea(it.cropLeft, it.cropTop, it.cropRight, it.cropBottom), it.blurry, it.text, it.reading)
        },
        name = draft.name,
        brand = draft.brand,
        text = draft.text,
        textEdited = draft.textEdited,
        items = items.sortedBy { it.position }.map { ListItem(it.text, it.level) },
        itemsEdited = draft.itemsEdited,
        contains = answer(draft.containsState, Place.CONTAINS),
        traces = answer(draft.tracesState, Place.TRACES),
        confirmed = confirmed,
        offStatus = draft.offStatus,
        baseStatus = draft.baseStatus,
    )
}

internal fun Draft.toRows(): DraftRows {
    val code = barcode.value
    val row = DraftRow(
        code, createdAt.toEpochMilli(), reason, baseVersion, name, brand, text, textEdited, itemsEdited,
        Step.TEXT in confirmed, Step.LIST in confirmed, Step.CONTAINS in confirmed, Step.TRACES in confirmed,
        contains?.state, traces?.state, offStatus, baseStatus,
    )
    return DraftRows(
        row,
        photos.mapIndexed { index, photo ->
            with(photo) { DraftPhotoRow(code, index + 1, file, crop.left, crop.top, crop.right, crop.bottom, blurry, text, reading) }
        },
        items.mapIndexed { index, item -> DraftItemRow(code, index + 1, item.level, item.text) },
        contains.allergens.map { DraftAllergenRow(code, Place.CONTAINS, it) } + traces.allergens.map { DraftAllergenRow(code, Place.TRACES, it) },
    )
}

internal fun AnswerState.toAnswer(listed: Set<Allergen>) = when (this) {
    AnswerState.NONE_STATED -> AllergenAnswer.NoneStated
    AnswerState.UNCHECKED -> AllergenAnswer.Unchecked
    AnswerState.LISTED -> AllergenAnswer.Listed(listed)
}

internal val AllergenAnswer.state
    get() = when (this) {
        is AllergenAnswer.Listed -> AnswerState.LISTED
        AllergenAnswer.NoneStated -> AnswerState.NONE_STATED
        AllergenAnswer.Unchecked -> AnswerState.UNCHECKED
    }

internal val AllergenAnswer?.allergens: Set<Allergen> get() = (this as? AllergenAnswer.Listed)?.allergens.orEmpty()
