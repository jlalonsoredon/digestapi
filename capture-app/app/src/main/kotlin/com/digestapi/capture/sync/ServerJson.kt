package com.digestapi.capture.sync

import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.domain.Withdrawal
import java.time.DateTimeException
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Lee las respuestas del servidor. Un campo de más no importa: dentro de `/v1/` se pueden añadir. */
internal fun productFrom(json: JsonObject, asked: Barcode): ServerProduct? = reading {
    require(json.text("barcode") == asked.value) { "Es otro producto" }
    val at = json.optionalText("withdrawnAt")
    val withdrawal = if (at == null) null else Withdrawal(Instant.parse(at), json.text("withdrawnReason"))
    val product = Product(json.list("versions").map { versionFrom(asked, it.fields()) }, withdrawal)
    val checks = json.list("checks").map { it.fields() }.map {
        AllergenCheck(
            asked, it.int("version"), Allergen.valueOf(it.text("allergen")), it.text("synonym"), it.text("reviewer"), Instant.parse(it.text("at")),
        )
    }
    require(checks.all { it.version <= product.versions.size }) { "Revisión sin su versión" }
    ServerProduct(product, checks)
}

private fun versionFrom(barcode: Barcode, json: JsonObject) = Version(
    barcode = barcode,
    number = json.int("number"),
    name = json.text("name"),
    brand = json.text("brand"),
    text = json.text("text"),
    items = json.list("items").map { it.fields() }.map { ListItem(it.text("text"), it.int("level")) },
    contains = answerFrom(json["contains"].fields()),
    traces = answerFrom(json["traces"].fields()),
    photos = json.list("photos").map { VersionPhoto("", it.string()) },
    reason = Reason.valueOf(json.text("reason")),
    reviewer = json.text("reviewer"),
    approvedAt = Instant.parse(json.text("approvedAt")),
    tableVersion = json.text("tableVersion"),
)

private fun answerFrom(json: JsonObject): AllergenAnswer {
    val allergens = json.list("allergens").map { Allergen.valueOf(it.string()) }.toSet()
    return when (json.text("state")) {
        "listed" -> AllergenAnswer.Listed(allergens)
        "none_stated" -> AllergenAnswer.NoneStated
        "unchecked" -> AllergenAnswer.Unchecked
        else -> throw IllegalArgumentException("Estado no previsto")
    }
}

internal fun synonymsFrom(json: JsonObject): List<Synonym>? = reading {
    json.list("synonyms").map { it.fields() }.map { Synonym(it.text("name"), it.text("ingredientId"), Instant.parse(it.text("at"))) }
}

internal fun doubtsFrom(json: JsonObject): List<RemoteDoubt>? = reading {
    json.list("products").map { it.fields() }.map { product ->
        val allergens = product.list("doubts").map { Allergen.valueOf(it.fields().text("allergen")) }.toSet()
        require(allergens.isNotEmpty()) { "Sin alérgenos en duda" }
        RemoteDoubt(Barcode.restore(product.text("barcode")), product.text("name"), allergens)
    }
}

/**
 * La tabla descargada, en el formato de la que va dentro de la app. Los ingredientes nuevos no se cogen: están sin clasificar y no cuentan
 * como reconocidos. Los sinónimos van aparte.
 */
internal fun tableFrom(json: JsonObject): String? = reading {
    val catalog = json.list("catalog").map { it.fields() }
    require(catalog.isNotEmpty()) { "Tabla vacía" }
    val rows = catalog.flatMap { ingredient ->
        val id = ingredient.text("id")
        val name = ingredient.text("name")
        val linked = ingredient["allergens"].fields()
        val allergens = linked.list("list").map { it.string() }
        // Sin este dato, un alérgeno por comprobar parecería que no lo hay.
        require(linked.text("state") == if (allergens.isEmpty()) "none_linked" else "linked") { "Alérgenos sin comprobar" }
        (listOf(name) + (ingredient.list("names").map { it.string() } - name)).mapIndexed { index, written ->
            listOf(id, if (index == 0) "1" else "0", written, allergens.joinToString(",")).onEach {
                require(it.none { sign -> sign in "\t\n\r" }) { "Nombre no válido" }
            }.joinToString("\t")
        }
    }
    (listOf("#version\t${json.text("tableVersion")}") + rows).joinToString("\n").also { IngredientTable.parse(it) }
}

/** Nulo si algo no es como dice el contrato. */
internal fun <T> reading(work: () -> T): T? = try {
    work()
} catch (_: IllegalArgumentException) {
    null
} catch (_: DateTimeException) {
    null
}

internal fun JsonElement?.fields(): JsonObject = requireNotNull(this as? JsonObject) { "Falta un objeto" }
internal fun JsonElement?.string(): String = requireNotNull((this as? JsonPrimitive)?.takeIf { it.isString }) { "Falta un texto" }.content
internal fun JsonObject.list(field: String): JsonArray = requireNotNull(this[field] as? JsonArray) { "Falta $field" }
internal fun JsonObject.text(field: String) = this[field].string()
internal fun JsonObject.optionalText(field: String) = this[field]?.takeIf { it !is JsonNull }?.string()
internal fun JsonObject.int(field: String) =
    requireNotNull((this[field] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()) { "Falta $field" }
