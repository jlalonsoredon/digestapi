package com.digestapi.readingtest.scoring

import kotlin.test.Test
import kotlin.test.assertEquals

class IngredientSplitterTest {
    private fun check(text: String, vararg expected: String) =
        assertEquals(expected.toList(), IngredientSplitter.split(text))

    @Test
    fun `separan los signos y no los saltos de linea`() =
        check("Agua, sal; aroma:\nvainilla (azúcar [cacao]).", "Agua", "sal", "aroma", "vainilla", "azúcar", "cacao")

    @Test
    fun `la y suelta separa como una coma`() = check("sal y acidulante, yema, soya", "sal", "acidulante", "yema", "soya")

    @Test
    fun `la coma decimal no separa`() = check("harina de trigo 6,4%, sal", "harina de trigo 6,4%", "sal")

    @Test
    fun `una cantidad entre parentesis se une al ingrediente anterior`() = check(
        "Tomate (165 g para producir 100 g), queso (14,5%) [leche, sal]",
        "Tomate 165 g para producir 100 g", "queso 14,5%", "leche", "sal",
    )

    @Test
    fun `un porcentaje que abre una lista pertenece a su ingrediente`() =
        check("18,5% salsa (17,5% puré, sal)", "18,5% salsa", "17,5% puré", "sal")

    @Test
    fun `un aditivo entre parentesis es un ingrediente`() = check("potenciador (E 621)", "potenciador", "E 621")

    @Test
    fun `un signo suelto no es un ingrediente`() = check("agua, *, sal*, **.", "agua", "sal*")
}
