package com.digestapi.capture.domain

import java.time.Instant

/** Parte de la foto que se conserva, en fracciones de la foto ya derecha. */
data class CropArea(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f && left < right && top < bottom) {
            "Recorte no válido"
        }
    }

    /** Mueve una esquina sin salir de la foto ni cruzarse con la contraria. */
    fun moving(corner: Corner, x: Float, y: Float): CropArea {
        val moved = when (corner) {
            Corner.TOP_LEFT, Corner.BOTTOM_LEFT -> copy(left = (left + x).coerceIn(0f, maxOf(0f, right - MIN_SIDE)))
            Corner.TOP_RIGHT, Corner.BOTTOM_RIGHT -> copy(right = (right + x).coerceIn(minOf(1f, left + MIN_SIDE), 1f))
        }
        return when (corner) {
            Corner.TOP_LEFT, Corner.TOP_RIGHT -> moved.copy(top = (top + y).coerceIn(0f, maxOf(0f, bottom - MIN_SIDE)))
            Corner.BOTTOM_LEFT, Corner.BOTTOM_RIGHT -> moved.copy(bottom = (bottom + y).coerceIn(minOf(1f, top + MIN_SIDE), 1f))
        }
    }

    companion object {
        val FULL = CropArea(0f, 0f, 1f, 1f)
        private const val MIN_SIDE = 0.05f
    }
}

enum class Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

enum class ReadState { PENDING, READ, FAILED }

data class DraftPhoto(
    val file: String,
    val crop: CropArea,
    val blurry: Boolean = false,
    val text: String = "",
    val reading: ReadState = ReadState.PENDING,
)

enum class Reason { FIRST, LABEL_CHANGED, ERROR_FIXED }

enum class OffStatus { UNCHECKED, ABSENT, PRESENT }

enum class Step { TEXT, LIST, CONTAINS, TRACES, APPROVE }

/** Respuesta en «Contiene» o en «Trazas». Mientras no se elige ninguna, no hay respuesta. */
sealed interface AllergenAnswer {
    data class Listed(val allergens: Set<Allergen>) : AllergenAnswer {
        init {
            require(allergens.isNotEmpty()) { "Una lista de alérgenos no puede estar vacía" }
        }
    }

    data object NoneStated : AllergenAnswer
    data object Unchecked : AllergenAnswer
}

/** Producto en preparación. Cada cambio deja sin confirmar los pasos que dependen de él. */
@ConsistentCopyVisibility
data class Draft internal constructor(
    val barcode: Barcode,
    val createdAt: Instant,
    val reason: Reason,
    val baseVersion: Int?,
    val photos: List<DraftPhoto>,
    val name: String,
    val brand: String,
    val text: String,
    val textEdited: Boolean,
    val items: List<ListItem>,
    val itemsEdited: Boolean,
    val contains: AllergenAnswer?,
    val traces: AllergenAnswer?,
    val confirmed: Set<Step>,
    val offStatus: OffStatus,
    val baseStatus: BaseStatus,
) {
    val step get() = Step.entries.first { it !in confirmed }
    val canAddPhoto get() = photos.size < MAX_PHOTOS

    fun named(name: String, brand: String) = copy(name = name, brand = brand)

    /** El producto ya tiene versiones, recuperadas de una copia: esta captura, con su foto propia, pasa a ser la siguiente. */
    fun continuing(version: Int) =
        copy(reason = if (reason == Reason.FIRST) Reason.LABEL_CHANGED else reason, baseVersion = version)

    /** Ya estaba en nuestra base: lo capturado pasa a ser la versión siguiente, por el motivo que elige el usuario. */
    fun continuing(version: Int, reason: Reason): Draft {
        require(reason != Reason.FIRST) { "La primera versión ya existe" }
        return copy(reason = reason, baseVersion = version)
    }

    fun checkedInOff(status: OffStatus) = copy(offStatus = status)

    fun checkedInBase(status: BaseStatus) = copy(baseStatus = status)

    fun addPhoto(photo: DraftPhoto): Draft {
        check(canAddPhoto) { "Ya hay $MAX_PHOTOS fotos" }
        check(photos.none { it.file == photo.file }) { "Foto repetida" }
        return withPhotos(photos + photo)
    }

    fun removePhoto(file: String): Draft {
        val left = photos.filter { it.file != file }
        check(left.isNotEmpty()) { "Un producto necesita al menos una foto" }
        return withPhotos(left).withReadText()
    }

    fun recrop(file: String, crop: CropArea, blurry: Boolean): Draft =
        withPhotos(photos.map { if (it.file == file) DraftPhoto(file, crop, blurry) else it })

    /** [read] es nulo si la lectura falló. Se descarta si la foto o su recorte ya no son los que se leyeron. */
    fun withReading(file: String, crop: CropArea, read: String?): Draft {
        if (photos.none { it.file == file && it.crop == crop }) return this
        val state = if (read == null) ReadState.FAILED else ReadState.READ
        val updated = copy(photos = photos.map { if (it.file == file) it.copy(text = read.orEmpty(), reading = state) else it })
        return if (read == null) updated else updated.withReadText()
    }

    fun editText(text: String): Draft = if (text == this.text) this else withText(text, edited = text.isNotEmpty())

    fun editItems(items: List<ListItem>): Draft = copy(items = items, itemsEdited = true).listChanged()

    /** La lista es la misma, pero ya no significa lo mismo. */
    internal fun reviewAgain(): Draft = listChanged()

    /** Nulo para dejarlo sin elegir. */
    fun answerContains(answer: AllergenAnswer?) = copy(contains = answer, confirmed = confirmed - Step.CONTAINS)

    fun answerTraces(answer: AllergenAnswer?) = copy(traces = answer, confirmed = confirmed - Step.TRACES)

    fun confirm(step: Step): Draft {
        check(step != Step.APPROVE && Step.entries.take(step.ordinal).all { it in confirmed }) { "Faltan pasos anteriores a $step" }
        when (step) {
            Step.TEXT -> check(text.isNotBlank()) { "Falta el texto" }
            Step.CONTAINS -> checkNotNull(contains) { "Falta elegir qué contiene" }
            Step.TRACES -> checkNotNull(traces) { "Falta elegir las trazas" }
            else -> Unit
        }
        return copy(confirmed = confirmed + step)
    }

    /** El texto se conserva hasta que haya una lectura que lo sustituya. */
    private fun withPhotos(photos: List<DraftPhoto>) =
        copy(photos = photos, textEdited = false, confirmed = emptySet(), contains = null, traces = null)

    private fun withReadText(): Draft {
        val read = photos.map { it.text }.filter { it.isNotBlank() }.joinToString("\n")
        return if (textEdited || read.isEmpty() || read == text) this else withText(read, edited = false).copy(confirmed = emptySet())
    }

    private fun withText(text: String, edited: Boolean) = copy(
        text = text,
        textEdited = edited,
        items = IngredientList.parse(text),
        itemsEdited = false,
        confirmed = if (text.isBlank()) emptySet() else confirmed,
    ).listChanged()

    private fun listChanged() = copy(contains = null, traces = null, confirmed = confirmed intersect setOf(Step.TEXT))

    companion object {
        const val MAX_PHOTOS = 4

        fun start(barcode: Barcode, photo: DraftPhoto, createdAt: Instant) = restore(
            barcode, createdAt, Reason.FIRST, null, listOf(photo), "", "", "", false, emptyList(), false, null, null, emptySet(),
            OffStatus.UNCHECKED,
        )

        /** Para borradores ya guardados. */
        @Suppress("LongParameterList")
        fun restore(
            barcode: Barcode,
            createdAt: Instant,
            reason: Reason,
            baseVersion: Int?,
            photos: List<DraftPhoto>,
            name: String,
            brand: String,
            text: String,
            textEdited: Boolean,
            items: List<ListItem>,
            itemsEdited: Boolean,
            contains: AllergenAnswer?,
            traces: AllergenAnswer?,
            confirmed: Set<Step>,
            offStatus: OffStatus,
            baseStatus: BaseStatus = BaseStatus.UNCHECKED,
        ): Draft {
            require(photos.size in 1..MAX_PHOTOS) { "Un borrador lleva de una a $MAX_PHOTOS fotos" }
            return Draft(
                barcode, createdAt, reason, baseVersion, photos, name, brand, text, textEdited, items, itemsEdited, contains, traces,
                confirmed, offStatus, baseStatus,
            )
        }
    }
}
