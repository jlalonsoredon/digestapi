package com.digestapi.capture.domain

import java.time.Instant

/** Lo que falta para aprobar. La foto no está porque un borrador siempre tiene al menos una. */
enum class Missing { NAME, TEXT, LIST, CONTAINS, TRACES }

object Approval {
    fun missing(draft: Draft): List<Missing> = with(draft) {
        listOfNotNull(
            Missing.NAME.takeIf { name.isBlank() },
            Missing.TEXT.takeIf { text.isBlank() || Step.TEXT !in confirmed },
            Missing.LIST.takeIf { Step.LIST !in confirmed },
            Missing.CONTAINS.takeIf { contains == null || Step.CONTAINS !in confirmed },
            Missing.TRACES.takeIf { traces == null || Step.TRACES !in confirmed },
        )
    }

    /** Única forma de pasar de borrador a versión. [previous] es la última versión que ya hay. */
    fun approve(draft: Draft, photos: List<VersionPhoto>, previous: Int?, reviewer: String, at: Instant, tableVersion: String): Version {
        val missing = missing(draft)
        check(missing.isEmpty()) { "Falta $missing" }
        require(photos.size == draft.photos.size) { "Hace falta un recorte por foto" }
        return Version(
            draft.barcode, (previous ?: 0) + 1, draft.name.trim(), draft.brand.trim(), draft.text, draft.items,
            checkNotNull(draft.contains), checkNotNull(draft.traces), photos, draft.reason, reviewer.trim(), at, tableVersion,
        )
    }
}
