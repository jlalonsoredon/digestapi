package com.digestapi.capture.domain

/** Código de producto comprobado: 13 cifras, u 8 si es EAN-8. */
@ConsistentCopyVisibility
data class Barcode private constructor(val value: String) {
    override fun toString() = value

    companion object {
        private val INTERNAL_13 = listOf(20..29, 40..49, 200..299)
        private val INTERNAL_8 = listOf(0..99, 200..299)

        /** [upcE] lo indica quien escanea: escrito, un código de 8 cifras se toma como EAN-8. */
        fun parse(raw: String, upcE: Boolean = false): BarcodeResult {
            val digits = raw.filterNot(Char::isWhitespace)
            if (digits.any { it !in '0'..'9' }) return BarcodeResult.NotAProductCode
            val code = when {
                upcE -> expandUpcE(digits)?.let { "0$it" }
                digits.length == 12 -> "0$digits"
                digits.length == 13 || digits.length == 8 -> digits
                else -> null
            } ?: return BarcodeResult.NotAProductCode
            val internal = if (code.length == 8) INTERNAL_8 else INTERNAL_13
            return when {
                !hasValidCheckDigit(code) -> BarcodeResult.WrongCheckDigit
                internal.any { code.take(3).toInt() in it } -> BarcodeResult.StoreInternal
                else -> BarcodeResult.Valid(Barcode(code))
            }
        }

        /** Para códigos ya guardados. */
        fun restore(code: String): Barcode {
            val result = parse(code)
            require(result is BarcodeResult.Valid && result.barcode.value == code) { "Código guardado no válido" }
            return result.barcode
        }

        private fun hasValidCheckDigit(code: String): Boolean =
            code.reversed().mapIndexed { index, digit -> (digit - '0') * if (index % 2 == 0) 1 else 3 }.sum() % 10 == 0

        private fun expandUpcE(code: String): String? {
            if (code.length != 8 || code[0] !in "01") return null
            val body = code.substring(1, 7)
            val expanded = when (val last = body[5]) {
                '0', '1', '2' -> body.take(2) + last + "0000" + body.substring(2, 5)
                '3' -> body.take(3) + "00000" + body.substring(3, 5)
                '4' -> body.take(4) + "00000" + body[4]
                else -> body.take(5) + "0000" + last
            }
            return code[0] + expanded + code[7]
        }
    }
}

sealed interface BarcodeResult {
    data class Valid(val barcode: Barcode) : BarcodeResult
    data object WrongCheckDigit : BarcodeResult
    data object StoreInternal : BarcodeResult
    data object NotAProductCode : BarcodeResult
}
