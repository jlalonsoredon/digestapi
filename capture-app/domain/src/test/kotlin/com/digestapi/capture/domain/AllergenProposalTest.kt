package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AllergenProposalTest {
    private val table = IngredientTable.parse(
        """
        #version	prueba-1
        en:wheat-flour	1	Harina de trigo	GLUTEN
        en:barley	1	Cebada	GLUTEN
        en:milk	1	Leche	MILK
        en:whey	1	Suero de leche	MILK
        en:coconut-milk	1	Leche de coco	
        en:soya-lecithin	1	Lecitina de soja	SOY
        en:sugar	1	Azúcar	
        """.trimIndent(),
    )

    private fun of(text: String) = AllergenProposal.of(text, table)
    private fun draft(text: String) =
        Draft.start(Barcode.restore("8412345678905"), DraftPhoto("a.jpg", CropArea.FULL), Instant.EPOCH).editText(text).confirm(Step.TEXT)

    @Test
    fun `propone con las palabras de la etiqueta como motivo`() {
        val found = of("Azúcar, harina de TRIGO, suero de leche").contains.found
        assertEquals(
            listOf(FoundAllergen(Allergen.GLUTEN, listOf("harina de TRIGO")), FoundAllergen(Allergen.MILK, listOf("suero de leche"))),
            found,
        )
    }

    @Test
    fun `junta los motivos de un mismo alérgeno sin repetirlos`() = assertEquals(
        listOf(FoundAllergen(Allergen.GLUTEN, listOf("harina de trigo", "cebada"))),
        of("harina de trigo, cebada, Harina de trigo").contains.found,
    )

    @Test
    fun `las trazas van aparte`() {
        val proposal = of("azúcar. Puede contener trazas de huevo y frutos secos.")
        assertEquals(emptyList(), proposal.contains.found)
        assertEquals(listOf(Allergen.EGG, Allergen.NUTS), proposal.traces.found.map { it.allergen })
    }

    @Test
    fun `la frase contiene también cuenta`() =
        assertEquals(listOf(Allergen.SULPHITES), of("azúcar. Contiene sulfitos").contains.found.map { it.allergen })

    @Test
    fun `sale en los dos pasos si está en los dos sitios`() {
        val proposal = of("leche. Puede contener leche")
        assertEquals(listOf(Allergen.MILK), proposal.contains.found.map { it.allergen })
        assertEquals(listOf(Allergen.MILK), proposal.traces.found.map { it.allergen })
    }

    @Test
    fun `vale el nombre más largo`() = assertEquals(emptyList(), of("leche de coco").contains.found)

    @Test
    fun `marca en el texto las palabras que lo motivan`() {
        val place = of("azúcar, harina de trigo, leche de coco. Contiene leche.").contains
        assertEquals(listOf("harina de trigo", "leche"), place.marks.map { place.text.substring(it) })
        assertEquals(place.text.lastIndexOf("leche"), place.marks.last().first)
    }

    @Test
    fun `lo propuesto sale marcado al confirmar la lista`() {
        val draft = draft("harina de trigo. Puede contener soja").confirmList(table)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.GLUTEN)), draft.contains)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.SOY)), draft.traces)
        assertEquals(Step.CONTAINS, draft.step)
    }

    @Test
    fun `si no detecta nada no hay nada elegido`() {
        val draft = draft("azúcar").confirmList(table)
        assertNull(draft.contains)
        assertNull(draft.traces)
    }

    @Test
    fun `volver a confirmar la misma lista no deshace lo elegido`() {
        val draft = draft("harina de trigo").confirmList(table).toggleContains(Allergen.GLUTEN)
        assertNull(draft.contains)
        assertEquals(draft, draft.confirmList(table))
    }

    @Test
    fun `si cambia la lista se propone otra vez`() {
        val draft = draft("harina de trigo").confirmList(table).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
        val again = draft.editText("leche").confirm(Step.TEXT).confirmList(table)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.MILK)), again.contains)
        assertEquals(Step.CONTAINS, again.step)
    }

    @Test
    fun `marcar un alérgeno quita no indica ninguno y sin comprobar`() {
        val draft = draft("azúcar").confirmList(table)
        listOf(AllergenAnswer.NoneStated, AllergenAnswer.Unchecked).forEach {
            assertEquals(AllergenAnswer.Listed(setOf(Allergen.EGG)), draft.answerContains(it).toggleContains(Allergen.EGG).contains)
            assertEquals(AllergenAnswer.Listed(setOf(Allergen.EGG)), draft.answerTraces(it).toggleTraces(Allergen.EGG).traces)
        }
    }

    @Test
    fun `quitar el último alérgeno no elige nada por el usuario`() {
        val draft = draft("harina de trigo. Trazas: puede contener soja").confirmList(table)
        assertNull(draft.toggleContains(Allergen.GLUTEN).contains)
        assertNull(draft.toggleTraces(Allergen.SOY).traces)
    }

    @Test
    fun `avisa de cada alérgeno detectado que no está marcado`() {
        val place = of("harina de trigo, leche").contains
        assertEquals(emptyList(), place.unmarked(AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.GLUTEN, Allergen.EGG))))
        assertEquals(listOf(Allergen.MILK), place.unmarked(AllergenAnswer.Listed(setOf(Allergen.GLUTEN))))
        listOf(null, AllergenAnswer.NoneStated, AllergenAnswer.Unchecked).forEach {
            assertEquals(listOf(Allergen.GLUTEN, Allergen.MILK), place.unmarked(it))
        }
    }

    @Test
    fun `cuenta los ingredientes sin reconocer`() =
        assertEquals(listOf(ListItem("extracto raro", 0)), table.unrecognized(IngredientList.parse("azúcar, extracto raro, leche")))
}
