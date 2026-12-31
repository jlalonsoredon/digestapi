package com.digestapi.capture.domain

import java.time.Instant

/** Cuándo y por qué se retiró un producto. */
data class Withdrawal(val at: Instant, val reason: String) {
    init {
        require(reason.isNotBlank()) { "Falta el motivo de la retirada" }
    }
}

/** Producto aprobado con todas sus versiones, de la primera a la última. */
data class Product(val versions: List<Version>, val withdrawal: Withdrawal? = null) {
    val barcode get() = versions.first().barcode

    init {
        require(versions.isNotEmpty()) { "Un producto tiene al menos una versión" }
        require(versions.all { it.barcode == versions.first().barcode }) { "Las versiones son de productos distintos" }
        require(versions.map { it.number } == (1..versions.size).toList()) { "Las versiones suben de una en una desde 1" }
    }
}
