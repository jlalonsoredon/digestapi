package com.digestapi.capture.domain

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue

/** CE-004 con los 20 textos correctos, que no están en el repositorio. Si faltan, la prueba se omite. */
class RealLabelsTest {
    private val data = File(System.getProperty("dataFolder"))

    /** Nombres con los que el usuario confirmó los alérgenos. */
    private val names = Allergen.entries.associateBy { it.label } + mapOf(
        "cacahuetes" to Allergen.PEANUT,
        "frutos secos" to Allergen.NUTS,
        "almendras" to Allergen.NUTS,
        "nueces" to Allergen.NUTS,
    )

    private fun File.field(name: String) = readLines().single { it.startsWith("$name:") }.substringAfter(':').trim()

    private fun File.confirmed(name: String): Set<Allergen> {
        val value = field(name)
        return if (value == NONE) emptySet() else value.split(',').map { names.getValue(it.trim()) }.toSet()
    }

    @Test
    fun `propone todos los alérgenos confirmados y ninguno de más`() {
        val tableFile = File(data, "app-captura/ingredients.tsv")
        val labels = File(data, "prueba-lectura").listFiles { file -> Regex("\\d\\d\\.txt").matches(file.name) }.orEmpty().sorted()
        assumeTrue(tableFile.exists() && labels.isNotEmpty(), "Faltan los datos locales")
        assertEquals(20, labels.size)
        val table = IngredientTable.parse(tableFile.readText())
        val wrong = labels.mapNotNull { label ->
            val traces = label.field("TRAZAS").takeIf { it != NONE }?.let { "\nPuede contener trazas de $it." }.orEmpty()
            val proposal = AllergenProposal.of("Ingredientes: ${label.field("INGREDIENTES")}$traces", table)
            val found = listOf(proposal.contains, proposal.traces).map { place -> place.found.map { it.allergen }.toSet() }
            val expected = listOf(label.confirmed("CONTIENE"), label.confirmed("TRAZAS"))
            if (found == expected) null else "${label.name}: propone $found y debía proponer $expected"
        }
        assertEquals(emptyList(), wrong)
    }

    private companion object {
        const val NONE = "no indica ninguno"
    }
}
