package com.digestapi.readingtest.storage

import android.graphics.BitmapFactory
import com.digestapi.readingtest.readers.TextReader
import com.digestapi.readingtest.scoring.AllergenChecker
import com.digestapi.readingtest.scoring.IngredientTable
import com.digestapi.readingtest.scoring.LabelFile
import com.digestapi.readingtest.scoring.Reading
import com.digestapi.readingtest.scoring.ReaderResult
import com.digestapi.readingtest.scoring.ReportBuilder
import com.digestapi.readingtest.scoring.reportText
import org.json.JSONArray
import org.json.JSONObject

/** Lee todos los recortes con todos los lectores. Si se interrumpió, sigue con lo que falta sin repetir nada. */
fun readAll(store: LabelStore, readers: List<TextReader>, onProgress: (done: Int, total: Int) -> Unit) {
    val ids = store.ids()
    val crops = ids.associateWith { id -> checkNotNull(store.crop(id)) { "Falta el recorte de la etiqueta $id" } }
    store.fixFingerprint()
    var done = 0
    readers.forEach { reader ->
        crops.forEach { (id, crop) ->
            if (store.reading(reader.id, id) == null) {
                val result = runCatching {
                    val image = checkNotNull(BitmapFactory.decodeFile(crop.path)) { "No se pudo abrir el recorte" }
                    reader.read(image).also { check(it.isNotBlank()) { "No devolvió texto" } }
                }
                val error = result.exceptionOrNull()?.toString()
                store.saveReading(StoredReading(id, reader.id, reader.version, reader.settings, result.getOrNull(), error))
            }
            onProgress(++done, ids.size * readers.size)
        }
    }
}

/** Calcula el informe con las lecturas guardadas, lo guarda y devuelve su texto. */
fun buildReport(store: LabelStore, readers: List<String>): String {
    val stored = readers.flatMap { reader ->
        store.ids().map { id -> checkNotNull(store.reading(reader, id)) { "Falta leer la etiqueta $id con $reader" } }
    }
    val table = IngredientTable.parse(store.table.readText())
    val references = store.ids().map { LabelFile.parse(it, store.text(it).readText(), table) }
    val readings = stored.map { Reading(it.labelId, it.reader, it.text) }
    val warnings = buildList {
        if (!store.unchanged()) add("Han cambiado los textos correctos, la tabla o los recortes después de empezar a leer.")
        stored.groupBy { it.reader }.filterValues { all -> all.distinctBy { it.version to it.settings }.size > 1 }
            .keys.forEach { add("«$it» no ha leído todas las etiquetas con la misma versión y los mismos ajustes.") }
    }
    val results = ReportBuilder(AllergenChecker(table)).build(references, readings, readers)
    val text = reportText(results, references, readings, warnings)
    store.saveReport("informe.md", text)
    store.saveReport("informe.json", toJson(results, warnings))
    return text
}

private fun toJson(results: List<ReaderResult>, warnings: List<String>): String {
    val readers = results.map { result ->
        val labels = result.labels.map { label ->
            JSONObject()
                .put("etiqueta", label.labelId)
                .put("con_lectura", label.hasReading)
                .put("alergenos_bien", label.allergens.correct)
                .put("omitidos", JSONArray(label.allergens.missed.map { "${it.allergen.label} (${it.place.label})" }))
                .put("inventados", JSONArray(label.allergens.invented.map { "${it.allergen.label} (${it.place.label})" }))
                .put("ingredientes_bien", label.ingredients.matched.size)
                .put("ingredientes_mal", JSONArray(label.ingredients.missed))
                .put("signos_mal", label.ingredients.signErrors)
                .put("sobrante", JSONArray(label.ingredients.leftover))
        }
        JSONObject()
            .put("lector", result.reader)
            .put("pasa", result.passes)
            .put("etiquetas_bien_en_alergenos", result.allergenLabelsCorrect)
            .put("ingredientes_bien", result.ingredientsCorrect)
            .put("ingredientes", result.ingredientsTotal)
            .put("etiquetas", JSONArray(labels))
    }
    return JSONObject().put("avisos", JSONArray(warnings)).put("lectores", JSONArray(readers)).toString(2)
}
