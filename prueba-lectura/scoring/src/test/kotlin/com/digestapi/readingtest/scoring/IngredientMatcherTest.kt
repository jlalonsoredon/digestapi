package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertEquals

class IngredientMatcherTest {
    private fun check(expected: String, read: String, matched: List<String>, missed: List<String> = emptyList()) =
        IngredientMatcher.match(expected, read).also {
            assertEquals(matched, it.matched)
            assertEquals(missed, it.missed)
        }

    @Test
    fun `1 no cuentan mayusculas ni espacios`() {
        check("harina de trigo, sal", "HARINA DE TRIGO,sal", listOf("harina de trigo", "sal"))
    }

    @Test
    fun `2 una coma decimal perdida es un fallo`() {
        check("harina de trigo 6,4%", "harina de trigo 64%", emptyList(), listOf("harina de trigo 6,4%"))
    }

    @Test
    fun `3 una tilde perdida es un fallo`() {
        check("azúcar", "azucar", emptyList(), listOf("azúcar"))
    }

    @Test
    fun `4 los signos se cuentan aparte`() {
        val result = check("salsa (agua, sal)", "salsa agua, sal", listOf("salsa", "agua", "sal"))
        assertEquals(2, result.signErrors)
    }

    @Test
    fun `5 un ingrediente que falta no arrastra a los siguientes`() {
        check("agua, sal, azúcar", "agua, azúcar", listOf("agua", "azúcar"), listOf("sal"))
    }

    @Test
    fun `6 el texto anadido figura como sobrante`() {
        val result = check("agua, sal", "agua, sal, limón", listOf("agua", "sal"))
        assertEquals(listOf("limón"), result.leftover)
    }

    @Test
    fun `una lectura perfecta no tiene sobrantes ni signos mal leidos`() {
        val text = "Base (64,1%): harina y sal [agua]."
        val result = check(text, text, listOf("Base 64,1%", "harina", "sal", "agua"))
        assertEquals(emptyList(), result.leftover)
        assertEquals(0, result.signErrors)
    }

    @Test
    fun `un ingrediente no vale dentro de otra palabra`() {
        check("salsa, sal", "salsa", listOf("salsa"), listOf("sal"))
    }

    @Test
    fun `dos ingredientes pegados valen`() {
        check("agua, sal", "aguasal", listOf("agua", "sal"))
    }

    @Test
    fun `un ingrediente fuera de su sitio es un fallo`() {
        check("agua, sal, aceite", "aceite, agua, sal", listOf("agua", "sal"), listOf("aceite"))
    }

    @Test
    fun `une las palabras partidas al final de la linea`() {
        check("aguardiente, sal", "aguar-\ndiente, sal", listOf("aguardiente", "sal"))
    }

    @Test
    fun `una y mal leida es un signo mal leido`() {
        val result = check("sal y agua", "sal v agua", listOf("sal", "agua"))
        assertEquals(1, result.signErrors)
    }

    @Test
    fun `una tilde escrita como caracter combinado es la misma letra`() {
        check("azúcar", "azu\u0301car", listOf("azúcar"))
    }

    @Test
    fun `la frase de trazas no cuenta como ingrediente`() {
        check("agua, soja", "agua. Puede contener soja", listOf("agua"), listOf("soja"))
    }

    @Test
    fun `una lectura vacia falla en todo`() {
        check("agua, sal", "", emptyList(), listOf("agua", "sal"))
    }
}
