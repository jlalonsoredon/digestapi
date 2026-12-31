package com.digestapi.capture.domain

import java.time.Instant

/** Borradores que salen de un producto aprobado. Hasta que se aprueban, sigue valiendo la versión anterior. */
object NewVersion {
    /** «Corrijo un error»: los datos y los recortes que ya hay, en [copies], porque los de la versión no se tocan. */
    fun errorFixed(version: Version, copies: List<String>, at: Instant): Draft {
        require(copies.size == version.photos.size) { "Hace falta una copia por recorte" }
        require(version.photos.none { it.file in copies }) { "Los recortes de la versión no se pueden usar en el borrador" }
        return Draft.restore(
            barcode = version.barcode,
            createdAt = at,
            reason = Reason.ERROR_FIXED,
            baseVersion = version.number,
            // El texto va entero en la primera foto: si se añade otra, el suyo se pone detrás.
            photos = copies.mapIndexed { index, file ->
                DraftPhoto(file, CropArea.FULL, text = if (index == 0) version.text else "", reading = ReadState.READ)
            },
            name = version.name,
            brand = version.brand,
            text = version.text,
            textEdited = true,
            items = version.items,
            itemsEdited = version.items != IngredientList.parse(version.text),
            contains = version.contains.reusable(),
            traces = version.traces.reusable(),
            confirmed = emptySet(),
            offStatus = OffStatus.UNCHECKED,
        )
    }

    /** «Ha cambiado la etiqueta»: foto nueva y sin nada de la etiqueta anterior, salvo el nombre y la marca. */
    fun labelChanged(version: Version, photo: DraftPhoto, at: Instant): Draft =
        Draft.start(version.barcode, photo, at).named(version.name, version.brand)
            .copy(reason = Reason.LABEL_CHANGED, baseVersion = version.number)

    /** «No indica ninguno» solo lo elige el usuario, también al corregir. */
    private fun AllergenAnswer.reusable() = takeIf { it != AllergenAnswer.NoneStated }
}
