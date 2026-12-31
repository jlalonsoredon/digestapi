package com.digestapi.capture.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class IngredientListTest {
    /** Cada nivel se escribe con un guion delante. */
    private fun list(text: String) = IngredientList.parse(text).map { "-".repeat(it.level) + it.text }

    @Test
    fun `un paréntesis abre un nivel`() =
        assertEquals(listOf("emulgente", "-lecitina de soja", "sal"), list("emulgente (lecitina de soja), sal"))

    @Test
    fun `niveles dentro de niveles`() =
        assertEquals(
            listOf("relleno", "-crema", "--leche", "--azúcar", "-cacao", "sal"),
            list("relleno [crema (leche, azúcar), cacao]; sal"),
        )

    @Test
    fun `la y separa igual que la coma`() {
        assertEquals(listOf("azúcar", "sal", "yema"), list("azúcar y sal Y yema"))
        assertEquals(listOf("leche", "soja"), list("leche y/o soja"))
    }

    @Test
    fun `una cantidad se queda con su ingrediente`() =
        assertEquals(
            listOf("harina de trigo (62 %)", "cacao 5,5%", "leche (mín. 3 %)", "agua"),
            list("harina de trigo (62 %), cacao 5,5%, leche (mín. 3 %), agua"),
        )

    @Test
    fun `tras los dos puntos va un subingrediente`() =
        assertEquals(listOf("colorante", "-E150d", "--contiene SULFITOS", "aromas"), list("colorante: E150d (contiene SULFITOS), aromas"))

    @Test
    fun `quita el título y une las líneas`() {
        assertEquals(listOf("harina de trigo", "sal"), list("INGREDIENTES: harina de\ntrigo, sal."))
        assertEquals(listOf("harina", "sal"), list("Ingredientes harina, sal"))
        assertEquals(listOf("mantequilla", "sal"), list("mante-\nquilla, sal"))
    }

    @Test
    fun `aguanta paréntesis descuadrados`() {
        assertEquals(listOf("a", "-b", "-c"), list("a (b, c"))
        assertEquals(listOf("a", "b"), list("a), b"))
    }

    @Test
    fun `las frases de alérgenos no entran en la lista`() {
        assertEquals(listOf("azúcar", "sal"), list("Azúcar, sal. Contiene leche. Puede contener soja.").map { it.lowercase() })
        assertEquals(listOf("sal"), list("Puede contener trazas de soja. Ingredientes: sal."))
    }

    @Test
    fun `separa las tres partes de la etiqueta`() {
        val parts = LabelParts.of("Sal, aroma (contiene leche). Contiene: gluten y soja. Puede contener trazas de huevo, apio.")
        assertEquals("Sal, aroma (contiene leche).", parts.ingredients)
        assertEquals("Contiene: gluten y soja.", parts.contains)
        assertEquals("Puede contener trazas de huevo, apio.", parts.traces)
    }

    @Test
    fun `reconoce la frase de trazas aunque cambie de línea`() =
        assertEquals("Pueden\ncontener soja", LabelParts.of("sal\nPueden\ncontener soja").traces)

    @Test
    fun `un texto vacío da una lista vacía`() = listOf("", " \n", "(), .").forEach { assertEquals(emptyList(), list(it)) }

    @Test
    fun `la etiqueta del diseño da 13 ingredientes`() =
        assertEquals(
            13,
            list(
                "INGREDIENTES: harina de TRIGO (62 %), azúcar, aceite de girasol, cacao desgrasado en polvo (5 %), suero de " +
                    "LECHE en polvo, jarabe de glucosa, extracto de cáscara de cacao, emulgente (lecitina de SOJA), gasificantes " +
                    "(bicarbonato sódico, bicarbonato amónico), sal. Puede contener trazas de HUEVO y FRUTOS DE CÁSCARA.",
            ).size,
        )
}
