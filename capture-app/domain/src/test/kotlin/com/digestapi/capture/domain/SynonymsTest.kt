package com.digestapi.capture.domain

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Historia 4: criterios 1 a 7. */
class SynonymsTest {
    private val table = IngredientTable.parse(
        listOf(
            "#version\tt",
            "en:sugar\t1\tAzúcar\t",
            "en:soya-lecithin\t1\tLecitina de soja\tSOY",
            "en:soya-lecithin\t0\tE322 de soja\tSOY",
            "en:milk\t1\tLeche\tMILK",
            "en:coconut-milk\t1\tLeche de coco\t",
            "en:salt\t1\tSal\t",
            "en:sea-salt\t1\tSal marina\t",
        ).joinToString("\n"),
    )
    private val at = Instant.ofEpochMilli(1_000)
    private val barcode = Barcode.restore("8412345678905")

    private fun synonym(name: String, id: String) = Synonym(name, id, at)
    private val lecitex = synonym("Lecitex", "en:soya-lecithin")
    private val linked = table.withSynonyms(listOf(lecitex))

    private fun draft(text: String) = Draft.start(barcode, DraftPhoto("a.jpg", CropArea.FULL), at).named("Pan", "").editText(text).confirm(Step.TEXT)

    private fun Draft.reviewed(table: IngredientTable) =
        confirmList(table).answerContains(contains ?: AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)

    private fun version(text: String, contains: AllergenAnswer, number: Int = 1) = Version(
        barcode, number, "Pan", "", text, IngredientList.parse(text), contains, AllergenAnswer.Unchecked, listOf(VersionPhoto("a.jpg", "00")),
        if (number == 1) Reason.FIRST else Reason.ERROR_FIXED, "Ana", at, "t",
    )

    @Test
    fun `el nombre se guarda como se compara`() {
        assertEquals("extracto raro", synonym(" Extracto  RARO ", "en:salt").name)
        assertEquals("extracto raro", synonym("Extracto raro (5 %)", "en:salt").name)
        assertFailsWith<IllegalArgumentException> { synonym("(5 %)", "en:salt") }
        assertFailsWith<IllegalArgumentException> { synonym("raro", " ") }
    }

    @Test
    fun `se reconoce con mayúsculas, espacios y porcentajes distintos`() {
        assertNull(table.recognize("lecitex"))
        listOf("lecitex", "LECITEX", " Lecitex  ", "lecitex (2 %)", "Lécitex").forEach {
            assertEquals("en:soya-lecithin", linked.recognize(it)?.id, it)
        }
        assertEquals("Lecitina de soja", linked.recognize("lecitex")?.name)
        assertNull(linked.recognize("lecitexa"))
    }

    @Test
    fun `hereda los alérgenos en la propuesta`() {
        val proposal = AllergenProposal.of("azúcar, lecitex. Puede contener lecitex", linked)
        assertEquals(listOf(FoundAllergen(Allergen.SOY, listOf("lecitex"))), proposal.contains.found)
        assertEquals(listOf(Allergen.SOY), proposal.traces.found.map { it.allergen })
        assertEquals(emptyList(), AllergenProposal.of("azúcar, lecitex", table).contains.found)
    }

    @Test
    fun `también si el nombre lleva un signo y no se encuentra en el texto seguido`() {
        val joined = table.withSynonyms(listOf(synonym("mezcla, rara", "en:soya-lecithin")))
        val items = listOf(ListItem("mezcla, rara", 0))
        val proposal = AllergenProposal.of("mezcla, rara", joined, items)
        assertEquals(listOf(FoundAllergen(Allergen.SOY, listOf("mezcla, rara"))), proposal.contains.found)
        assertEquals(emptyList(), proposal.contains.marks)
        val confirmed = draft("mezcla, rara").editItems(items).confirmList(joined)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.SOY)), confirmed.contains)
    }

    @Test
    fun `lo de la tabla manda sobre un sinónimo`() {
        val same = table.withSynonyms(listOf(synonym("azúcar", "en:milk")))
        assertEquals("en:sugar", same.recognize("azúcar")?.id)
        assertEquals(emptyList(), same.allergensIn("azúcar"))
        assertEquals(emptyList(), same.synonymAllergens("azúcar"))
    }

    @Test
    fun `sin su ingrediente en la tabla no reconoce nada`() {
        assertNull(table.withSynonyms(listOf(synonym("raro", "en:unknown"))).recognize("raro"))
    }

    @Test
    fun `poner otros sinónimos sustituye a los anteriores`() {
        val other = linked.withSynonyms(listOf(synonym("raro", "en:salt")))
        assertNull(other.recognize("lecitex"))
        assertEquals("en:salt", other.recognize("raro")?.id)
        assertEquals(emptyList(), linked.withSynonyms(emptyList()).allergensIn("lecitex"))
    }

    @Test
    fun `avisa de los alérgenos que dejarían de proponerse`() {
        val sugar = checkNotNull(table.ingredient("en:sugar"))
        assertEquals(setOf(Allergen.MILK), table.lostWith("leche rara", sugar))
        assertEquals(emptySet(), table.lostWith("leche rara", checkNotNull(table.ingredient("en:milk"))))
        assertEquals(emptySet(), table.lostWith("raro", sugar))
    }

    @Test
    fun `busca solo por lo escrito, sin proponer parecidos`() {
        assertEquals(emptyList(), table.search(""))
        assertEquals(emptyList(), table.search("s"))
        assertEquals(emptyList(), table.search("lecitino"))
        assertEquals(listOf("Sal", "Sal marina"), table.search(" SAL ").map { it.name })
        assertEquals(listOf("Leche de coco"), table.search("coco lec").map { it.name })
        assertEquals(listOf("Lecitina de soja"), table.search("e322").map { it.name })
        assertEquals(listOf("Lecitina de soja"), table.search("soja").map { it.name })
        assertEquals(setOf(Allergen.SOY), table.search("e322").single().allergens)
    }

    @Test
    fun `la búsqueda no encuentra sinónimos`() {
        assertEquals(emptyList(), linked.search("lecitex"))
    }

    @Test
    fun `un borrador revisado que cambia vuelve a la lista`() {
        val reviewed = draft("azúcar, lecitex").reviewed(table)
        val changed = reviewed.relinked(table, linked)
        assertEquals(setOf(Step.TEXT), changed.confirmed)
        assertEquals(null to null, changed.contains to changed.traces)
        assertEquals(reviewed.text to reviewed.items, changed.text to changed.items)
        assertEquals(AllergenAnswer.Listed(setOf(Allergen.SOY)), changed.confirmList(linked).contains)
    }

    @Test
    fun `al deshacerlo el borrador también vuelve a la lista`() {
        val reviewed = draft("azúcar, lecitex").reviewed(linked)
        val undone = reviewed.relinked(linked, table)
        assertEquals(Step.LIST, undone.step)
        assertNull(undone.contains)
        assertEquals(listOf("lecitex"), table.unrecognized(undone.items).map { it.text })
    }

    @Test
    fun `un borrador que no lo lleva o sin lista revisada no cambia`() {
        val other = draft("azúcar, sal").reviewed(table)
        assertEquals(other, other.relinked(table, linked))
        val early = draft("azúcar, lecitex")
        assertEquals(early, early.relinked(table, linked))
    }

    @Test
    fun `un borrador cambia también si solo cambian sus trazas`() {
        val reviewed = draft("azúcar. Puede contener lecitex").reviewed(table)
        assertEquals(Step.LIST, reviewed.relinked(table, linked).step)
    }

    @Test
    fun `un aprobado sin el alérgeno queda por revisar`() {
        val unmarked = version("azúcar, lecitex", AllergenAnswer.Listed(setOf(Allergen.MILK)))
        assertEquals(emptyList(), unmarked.doubts(table, emptyList()))
        val doubt = AllergenDoubt(Allergen.SOY, lecitex)
        assertEquals(listOf(doubt), unmarked.doubts(linked, emptyList()))
        listOf(AllergenAnswer.NoneStated, AllergenAnswer.Unchecked).forEach {
            assertEquals(listOf(doubt), version("lecitex", it).doubts(linked, emptyList()))
        }
        assertEquals(emptyList(), version("lecitex", AllergenAnswer.Listed(setOf(Allergen.SOY))).doubts(linked, emptyList()))
        assertEquals(emptyList(), version("azúcar", AllergenAnswer.NoneStated).doubts(linked, emptyList()))
    }

    @Test
    fun `también si el sinónimo va dentro de un ingrediente más largo`() {
        assertEquals(listOf(Allergen.SOY), version("lecitex en polvo", AllergenAnswer.NoneStated).doubts(linked, emptyList()).map { it.allergen })
    }

    @Test
    fun `lo que ya se detectaba sin el sinónimo no pone un producto por revisar`() {
        assertEquals(emptyList(), version("lecitina de soja", AllergenAnswer.NoneStated).doubts(linked, emptyList()))
    }

    @Test
    fun `una revisión solo vale para su versión, su alérgeno y su sinónimo`() {
        val first = version("lecitex", AllergenAnswer.NoneStated)
        val check = AllergenCheck(barcode, 1, Allergen.SOY, "lecitex", "Ana", at)
        assertEquals(emptyList(), first.doubts(linked, listOf(check)))
        listOf(check.copy(version = 2), check.copy(allergen = Allergen.MILK), check.copy(synonym = "otro"), check.copy(barcode = Barcode.restore("96385074")))
            .forEach { assertEquals(1, first.doubts(linked, listOf(it)).size, "$it") }
        assertEquals(1, version("lecitex", AllergenAnswer.NoneStated, 2).doubts(linked, listOf(check)).size)
        assertFailsWith<IllegalArgumentException> { check.copy(reviewer = " ") }
        assertFailsWith<IllegalArgumentException> { check.copy(version = 0) }
    }

    @Test
    fun `el borrador dice qué alérgenos de un sinónimo se aprueban sin marcar`() {
        val draft = draft("lecitex").confirmList(linked).answerContains(AllergenAnswer.Unchecked)
        assertEquals(listOf(AllergenDoubt(Allergen.SOY, lecitex)), draft.doubts(linked))
        assertEquals(emptyList(), draft("lecitex").confirmList(linked).doubts(linked))
    }

    @Test
    fun `los ingredientes nuevos salen una vez, con sus productos`() {
        val bread = Product(listOf(version("raro, sal, lecitex", AllergenAnswer.Unchecked), version("RARO (3 %)", AllergenAnswer.Unchecked, 2)))
        val soup = Product(listOf(version("raro, otro", AllergenAnswer.Unchecked)))
        assertEquals(
            listOf(NewIngredient("otro", listOf(soup)), NewIngredient("raro", listOf(bread, soup))),
            NewIngredient.of(listOf(bread, soup), linked),
        )
        assertEquals(listOf("lecitex", "otro", "raro"), NewIngredient.of(listOf(bread, soup), table).map { it.name })
    }
}
