package com.digestapi.capture.domain

import java.time.Instant

data class VersionPhoto(val file: String, val sha256: String)

/** Producto aprobado. No se modifica: una corrección es otra versión. */
@ConsistentCopyVisibility
data class Version private constructor(
    val barcode: Barcode,
    val number: Int,
    val name: String,
    val brand: String,
    val text: String,
    val items: List<ListItem>,
    val contains: AllergenAnswer,
    val traces: AllergenAnswer,
    val photos: List<VersionPhoto>,
    val reason: Reason,
    val approval: ApprovalData,
) {
    val reviewer get() = approval.reviewer
    val approvedAt get() = approval.at
    val tableVersion get() = approval.tableVersion

    init {
        require(number >= 1) { "Las versiones empiezan en 1" }
        require((number == 1) == (reason == Reason.FIRST)) { "Solo la primera versión es la primera captura" }
        require(name.isNotBlank()) { "Falta el nombre" }
        require(text.isNotBlank()) { "Falta el texto" }
        require(photos.size in 1..Draft.MAX_PHOTOS) { "Una versión lleva de una a ${Draft.MAX_PHOTOS} fotos" }
    }

    /** La misma versión con sus fotos en otros ficheros. Las huellas no cambian. */
    fun withPhotos(photos: List<VersionPhoto>): Version {
        require(photos.map { it.sha256 } == this.photos.map { it.sha256 }) { "Las fotos no son las mismas" }
        return copy(photos = photos.toList())
    }

    /** La misma, en otro lugar: solo para una que nunca se envió. */
    internal fun renumbered(number: Int, reason: Reason) = copy(number = number, reason = reason)

    /** Copia las listas para que nadie pueda cambiarlas desde fuera. */
    @Suppress("LongParameterList")
    constructor(
        barcode: Barcode,
        number: Int,
        name: String,
        brand: String,
        text: String,
        items: List<ListItem>,
        contains: AllergenAnswer,
        traces: AllergenAnswer,
        photos: List<VersionPhoto>,
        reason: Reason,
        reviewer: String,
        approvedAt: Instant,
        tableVersion: String,
    ) : this(
        barcode, number, name, brand, text, items.toList(), contains, traces, photos.toList(), reason,
        ApprovalData(reviewer, approvedAt, tableVersion),
    )
}

/** Quién revisó la versión, cuándo y con qué tabla de ingredientes. */
data class ApprovalData(val reviewer: String, val at: Instant, val tableVersion: String) {
    init {
        require(reviewer.isNotBlank()) { "Falta quién lo revisa" }
    }
}
