package com.digestapi.capture.domain

import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Los casos de `shared-tests/`, que también ejecuta el servidor. */
class SharedCasesTest {
    private fun read(name: String) = Json.parseToJsonElement(File(System.getProperty("sharedTests"), name).readText())

    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull

    private fun JsonObject.texts(name: String) = getValue(name).jsonArray.map { it.jsonPrimitive.contentOrNull }

    @Test
    fun `códigos`() = read("barcodes.json").jsonArray.map { it.jsonObject }.forEach { case ->
        val written = checkNotNull(case.text("written"))
        when (val result = Barcode.parse(written)) {
            is BarcodeResult.Valid -> assertEquals(case.text("barcode"), result.barcode.value, written)
            else -> assertEquals(case.text("error"), result.toString(), written)
        }
    }

    @Test
    fun `nombres`() = read("names.json").jsonArray.map { it.jsonObject }.forEach { case ->
        val text = checkNotNull(case.text("text"))
        assertEquals(case.text("key"), searchKey(text), text)
        assertEquals(case.text("nameKey"), nameKey(text), text)
    }

    @Test
    fun `enlaces y alérgenos en duda`() {
        val root = read("doubts.json").jsonObject
        val rows = root.getValue("catalog").jsonArray.map { it.jsonObject }.flatMap { ingredient ->
            ingredient.texts("names").mapIndexed { index, name ->
                listOf(ingredient.text("id"), if (index == 0) "1" else "0", name, ingredient.texts("allergens").joinToString(",")).joinToString("\t")
            }
        }
        val synonyms = root.getValue("synonyms").jsonArray.map { it.jsonObject }.map {
            Synonym(checkNotNull(it.text("name")), checkNotNull(it.text("ingredientId")), Instant.EPOCH)
        }
        val table = IngredientTable.parse((listOf("#version\tt") + rows).joinToString("\n")).withSynonyms(synonyms)
        root.getValue("cases").jsonArray.map { it.jsonObject }.forEach { case ->
            val items = case.texts("items").map { ListItem(checkNotNull(it), 0) }
            val marked = case.texts("contains").map { Allergen.valueOf(checkNotNull(it)) }.toSet()
            val version = Version(
                Barcode.restore("8412345678905"), 1, "Pan", "", "texto", items,
                if (marked.isEmpty()) AllergenAnswer.NoneStated else AllergenAnswer.Listed(marked), AllergenAnswer.Unchecked,
                listOf(VersionPhoto("a.jpg", "00")), Reason.FIRST, "Ana", Instant.EPOCH, "t",
            )
            assertEquals(case.texts("links"), items.map { table.recognize(it.text)?.id }, case.text("about"))
            assertEquals(
                case.texts("doubts"), version.doubts(table, emptyList()).map { "${it.allergen} ${it.synonym.name}" }, case.text("about"),
            )
        }
    }
}
