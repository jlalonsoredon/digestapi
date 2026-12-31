package com.digestapi.capture.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class BarcodeTest {
    private fun valid(code: String) = BarcodeResult.Valid(Barcode.restore(code))

    @Test
    fun `acepta un EAN-13 y un EAN-8 correctos`() {
        assertEquals(valid("8412345678905"), Barcode.parse("8412345678905"))
        assertEquals(valid("96385074"), Barcode.parse("96385074"))
    }

    @Test
    fun `no cuentan los espacios al escribirlo`() =
        assertEquals(valid("8412345678905"), Barcode.parse(" 8 412345 678905 "))

    @Test
    fun `un UPC y su EAN-13 son el mismo producto`() {
        assertEquals(valid("0012345000065"), Barcode.parse("012345000065"))
        assertEquals(Barcode.parse("0012345000065"), Barcode.parse("012345000065"))
    }

    @Test
    fun `un UPC corto se amplía antes de guardarlo`() {
        assertEquals(valid("0012345000065"), Barcode.parse("01234565", upcE = true))
        assertEquals(Barcode.parse("012000003455"), Barcode.parse("01234505", upcE = true))
        assertEquals(Barcode.parse("012300000451"), Barcode.parse("01234531", upcE = true))
        assertEquals(Barcode.parse("012340000053"), Barcode.parse("01234543", upcE = true))
    }

    @Test
    fun `rechaza una cifra de control equivocada`() {
        assertEquals(BarcodeResult.WrongCheckDigit, Barcode.parse("8412345678906"))
        assertEquals(BarcodeResult.WrongCheckDigit, Barcode.parse("96385075"))
    }

    @Test
    fun `rechaza los códigos internos de tienda`() {
        listOf("2000000000015", "2912345678900", "0212345678909", "0412345678903", "212345678909", "412345678903")
            .forEach { assertEquals(BarcodeResult.StoreInternal, Barcode.parse(withCheckDigit(it)), it) }
        listOf("20123451", "01234565").forEach { assertEquals(BarcodeResult.StoreInternal, Barcode.parse(it), it) }
    }

    @Test
    fun `los prefijos vecinos sí valen`() =
        listOf("0190000000000", "0300000000000", "0390000000000", "0500000000000", "1990000000000", "3000000000000")
            .map(::withCheckDigit).forEach { assertEquals(valid(it), Barcode.parse(it), it) }

    @Test
    fun `rechaza lo que no es un código de producto`() =
        listOf("", "123", "84123456789051", "84123A5678905", "٨٤١٢٣٤٥٦٧٨٩٠٥")
            .forEach { assertEquals(BarcodeResult.NotAProductCode, Barcode.parse(it), it) }

    private fun withCheckDigit(code: String): String {
        val body = code.dropLast(1)
        val sum = body.reversed().mapIndexed { index, digit -> digit.digitToInt() * if (index % 2 == 0) 3 else 1 }.sum()
        return body + (10 - sum % 10) % 10
    }
}
