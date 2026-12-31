package com.digestapi.capture.domain

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.Instant
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** Lo que lleva una copia. Al leerla, el fichero de cada foto se llama como su huella. */
data class Backup(
    val createdAt: Instant,
    val products: List<Product>,
    val synonyms: List<Synonym> = emptyList(),
    val checks: List<AllergenCheck> = emptyList(),
)

enum class BackupProblem { DAMAGED, TOO_NEW }

/** El archivo elegido no se puede recuperar. */
class BackupException(val problem: BackupProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/** Archivo de copia, versión 1: `specs/002-captura-movil/contracts/backup-format.md`. */
object BackupFormat {
    private const val FORMAT = "digestapi-backup"
    private const val VERSION = 1
    private const val MANIFEST = "manifest.json"
    private const val PRODUCTS = "products.json"
    private const val SYNONYMS = "synonyms.json"
    private const val NEW_INGREDIENTS = "new-ingredients.json"
    private val DATA = listOf(PRODUCTS, SYNONYMS, NEW_INGREDIENTS)
    private val PHOTO = Regex("photos/([0-9a-f]{64})\\.jpg")

    /** Por encima de esto no es una copia hecha por la app: evita que un archivo preparado llene la memoria o el móvil. */
    private const val MAX_DATA = 64L * 1024 * 1024
    private const val MAX_PHOTO = 64L * 1024 * 1024
    private val json = Json { prettyPrint = true }

    /** Falla si una foto ya no es la que se aprobó. No cierra [out]. */
    fun write(out: OutputStream, backup: Backup, table: IngredientTable, photo: (VersionPhoto) -> InputStream) {
        val products = backup.products
        val data = mapOf(
            PRODUCTS to JsonArray(products.map(::productToJson)),
            SYNONYMS to buildJsonObject {
                put("synonyms", JsonArray(backup.synonyms.map(::synonymToJson)))
                put("allergenChecks", JsonArray(backup.checks.map(::checkToJson)))
            },
            NEW_INGREDIENTS to newIngredients(products, table.withSynonyms(backup.synonyms)),
        ).mapValues { json.encodeToString(JsonElement.serializer(), it.value).toByteArray() }
        val photos = products.flatMap { it.versions }.flatMap { it.photos }.distinctBy { it.sha256 }
        val manifest = buildJsonObject {
            put("format", JsonPrimitive(FORMAT))
            put("version", JsonPrimitive(VERSION))
            put("createdAt", JsonPrimitive(backup.createdAt.toString()))
            put("products", JsonPrimitive(products.size))
            put(
                "files",
                JsonObject(
                    data.mapValues { JsonPrimitive(hashOf(it.value)) } +
                        photos.associate { photoName(it.sha256) to JsonPrimitive(it.sha256) },
                ),
            )
        }
        val zip = ZipOutputStream(out)
        zip.add(MANIFEST, json.encodeToString(JsonElement.serializer(), manifest).toByteArray())
        data.forEach { (name, bytes) -> zip.add(name, bytes) }
        // Un JPEG ya va comprimido.
        zip.setLevel(Deflater.NO_COMPRESSION)
        photos.forEach { item ->
            zip.putNextEntry(ZipEntry(photoName(item.sha256)))
            val hashing = HashingInput(photo(item), MAX_PHOTO)
            hashing.use { it.copyTo(zip) }
            if (hashing.hash() != item.sha256) throw IOException("Una foto guardada no cuadra con su huella")
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    /**
     * Comprueba el archivo entero. [photo] recibe cada foto antes de saber si el resto vale: lo que guarde hay que quitarlo si esto
     * falla. No cierra [input].
     */
    fun read(input: InputStream, photo: (sha256: String, content: InputStream) -> Unit): Backup = try {
        val hashes = mutableMapOf<String, String>()
        val contents = mutableMapOf<String, ByteArray>()
        var unexpected = false
        val zip = ZipInputStream(input)
        while (true) {
            val name = (zip.nextEntry ?: break).name
            val sha256 = PHOTO.matchEntire(name)?.groupValues?.get(1)
            if (name in hashes || (sha256 == null && name != MANIFEST && name !in DATA)) {
                // Se sigue leyendo: si es de una versión posterior, hay que decir eso.
                unexpected = true
                continue
            }
            val content = HashingInput(zip, if (sha256 == null) MAX_DATA else MAX_PHOTO)
            if (sha256 == null) contents[name] = ByteArrayOutputStream().also { content.copyTo(it) }.toByteArray() else photo(sha256, content)
            content.finish()
            hashes[name] = content.hash()
        }
        check(contents, hashes, unexpected)
    } catch (problem: BackupException) {
        throw problem
    } catch (problem: ZipException) {
        throw BackupException(BackupProblem.DAMAGED, problem)
    } catch (problem: EOFException) {
        throw BackupException(BackupProblem.DAMAGED, problem)
    } catch (problem: IllegalArgumentException) {
        // También los JSON mal escritos.
        throw BackupException(BackupProblem.DAMAGED, problem)
    } catch (problem: DateTimeException) {
        throw BackupException(BackupProblem.DAMAGED, problem)
    } catch (problem: ArithmeticException) {
        throw BackupException(BackupProblem.DAMAGED, problem)
    }

    private fun check(contents: Map<String, ByteArray>, hashes: Map<String, String>, unexpected: Boolean): Backup {
        val manifest = parse(requireNotNull(contents[MANIFEST]) { "Falta $MANIFEST" }).fields()
        require(manifest.text("format") == FORMAT) { "No es una copia de Digestapi" }
        val version = manifest.int("version")
        if (version > VERSION) throw BackupException(BackupProblem.TOO_NEW)
        require(version == VERSION && !unexpected) { "Contenido no previsto" }
        manifest.only("format", "version", "createdAt", "products", "files")
        val expected = manifest["files"].fields().mapValues { it.value.string() }
        require(expected == hashes - MANIFEST) { "Las huellas no cuadran" }
        require(hashes.all { (name, hash) -> PHOTO.matchEntire(name)?.let { it.groupValues[1] == hash } ?: true }) { "Una foto no cuadra" }
        val products = parse(contents.getValue(PRODUCTS)).list().map(::productFromJson)
        require(products.size == manifest.int("products") && products.distinctBy { it.barcode }.size == products.size) { "Productos" }
        val used = products.flatMap { it.versions }.flatMap { it.photos }.map { photoName(it.sha256) }.toSet()
        require(used == hashes.keys - DATA.toSet() - MANIFEST) { "Faltan o sobran fotos" }
        val synonyms = parse(contents.getValue(SYNONYMS)).fields()
        synonyms.only("synonyms", "allergenChecks")
        val names = synonyms["synonyms"].list().map(::synonymFromJson)
        require(names.distinctBy { it.name }.size == names.size) { "Sinónimos repetidos" }
        val checks = synonyms["allergenChecks"].list().map(::checkFromJson)
        require(checks.distinctBy { listOf(it.barcode, it.version, it.allergen, it.synonym) }.size == checks.size) { "Revisiones repetidas" }
        require(
            checks.all { check ->
                names.any { it.name == check.synonym } && products.any { it.barcode == check.barcode && check.version <= it.versions.size }
            },
        ) { "Revisión sin su versión o sin su sinónimo" }
        parse(contents.getValue(NEW_INGREDIENTS)).list()
        return Backup(date(manifest.text("createdAt")), products, names, checks)
    }

    private fun photoName(sha256: String) = "photos/$sha256.jpg"

    private fun ZipOutputStream.add(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun newIngredients(products: List<Product>, table: IngredientTable): JsonArray {
        val names = products.flatMap { product ->
            product.versions.flatMap { table.unrecognized(it.items) }.map { it.name to product.barcode.value }
        }
        return JsonArray(
            names.groupBy({ it.first }, { it.second }).toSortedMap().map { (name, barcodes) ->
                buildJsonObject {
                    put("name", JsonPrimitive(name))
                    put("barcodes", JsonArray(barcodes.distinct().map(::JsonPrimitive)))
                }
            },
        )
    }

    private fun productToJson(product: Product) = buildJsonObject {
        put("barcode", JsonPrimitive(product.barcode.value))
        put("withdrawnAt", JsonPrimitive(product.withdrawal?.at?.toString()))
        put("withdrawnReason", JsonPrimitive(product.withdrawal?.reason))
        put("versions", JsonArray(product.versions.map(::versionToJson)))
    }

    private fun synonymToJson(synonym: Synonym) = buildJsonObject {
        put("name", JsonPrimitive(synonym.name))
        put("originalName", JsonPrimitive(synonym.originalName))
        put("ingredientId", JsonPrimitive(synonym.ingredientId))
        put("createdAt", JsonPrimitive(synonym.createdAt.toString()))
    }

    private fun synonymFromJson(element: JsonElement): Synonym {
        val fields = element.fields()
        fields.only("name", "originalName", "ingredientId", "createdAt")
        val synonym = Synonym(fields.text("originalName"), fields.text("ingredientId"), date(fields.text("createdAt")))
        require(synonym.name == fields.text("name")) { "El nombre no es el del sinónimo" }
        return synonym
    }

    private fun checkToJson(check: AllergenCheck) = buildJsonObject {
        put("barcode", JsonPrimitive(check.barcode.value))
        put("version", JsonPrimitive(check.version))
        put("allergen", JsonPrimitive(check.allergen.name))
        put("synonym", JsonPrimitive(check.synonym))
        put("reviewer", JsonPrimitive(check.reviewer))
        put("at", JsonPrimitive(check.at.toString()))
    }

    private fun checkFromJson(element: JsonElement): AllergenCheck {
        val fields = element.fields()
        fields.only("barcode", "version", "allergen", "synonym", "reviewer", "at")
        return AllergenCheck(
            Barcode.restore(fields.text("barcode")), fields.int("version"), Allergen.valueOf(fields.text("allergen")), fields.text("synonym"),
            fields.text("reviewer"), date(fields.text("at")),
        )
    }

    private fun versionToJson(version: Version) = buildJsonObject {
        put("number", JsonPrimitive(version.number))
        put("name", JsonPrimitive(version.name))
        put("brand", JsonPrimitive(version.brand))
        put("text", JsonPrimitive(version.text))
        put(
            "items",
            JsonArray(
                version.items.map {
                    buildJsonObject {
                        put("level", JsonPrimitive(it.level))
                        put("text", JsonPrimitive(it.text))
                    }
                },
            ),
        )
        put("contains", answerToJson(version.contains))
        put("traces", answerToJson(version.traces))
        put("photos", JsonArray(version.photos.map { JsonPrimitive(it.sha256) }))
        put("reason", JsonPrimitive(version.reason.name))
        put("reviewer", JsonPrimitive(version.reviewer))
        put("approvedAt", JsonPrimitive(version.approvedAt.toString()))
        put("tableVersion", JsonPrimitive(version.tableVersion))
    }

    private fun answerToJson(answer: AllergenAnswer): JsonObject {
        val (state, allergens) = when (answer) {
            is AllergenAnswer.Listed -> LISTED to answer.allergens.sorted()
            AllergenAnswer.NoneStated -> NONE_STATED to emptyList()
            AllergenAnswer.Unchecked -> UNCHECKED to emptyList()
        }
        return buildJsonObject {
            put("state", JsonPrimitive(state))
            put("allergens", JsonArray(allergens.map { JsonPrimitive(it.name) }))
        }
    }

    private fun productFromJson(element: JsonElement): Product {
        val fields = element.fields()
        fields.only("barcode", "withdrawnAt", "withdrawnReason", "versions")
        val barcode = Barcode.restore(fields.text("barcode"))
        val at = fields.optionalText("withdrawnAt")
        val reason = fields.optionalText("withdrawnReason")
        require((at == null) == (reason == null)) { "Retirada incompleta" }
        val withdrawal = if (at == null || reason == null) null else Withdrawal(date(at), reason)
        return Product(fields["versions"].list().map { versionFromJson(barcode, it) }, withdrawal)
    }

    private fun versionFromJson(barcode: Barcode, element: JsonElement): Version {
        val fields = element.fields()
        fields.only(
            "number", "name", "brand", "text", "items", "contains", "traces", "photos", "reason", "reviewer", "approvedAt", "tableVersion",
        )
        return Version(
            barcode = barcode,
            number = fields.int("number"),
            name = fields.text("name"),
            brand = fields.text("brand"),
            text = fields.text("text"),
            items = fields["items"].list().map { itemFromJson(it) },
            contains = answerFromJson(fields["contains"]),
            traces = answerFromJson(fields["traces"]),
            photos = fields["photos"].list().map { it.string() }.map { VersionPhoto("$it.jpg", it) },
            reason = Reason.valueOf(fields.text("reason")),
            reviewer = fields.text("reviewer"),
            approvedAt = date(fields.text("approvedAt")),
            tableVersion = fields.text("tableVersion"),
        )
    }

    private fun itemFromJson(element: JsonElement): ListItem {
        val fields = element.fields()
        fields.only("level", "text")
        val item = ListItem(fields.text("text"), fields.int("level"))
        require(item.level >= 0 && item.text.isNotBlank()) { "Ingrediente no válido" }
        return item
    }

    private fun answerFromJson(element: JsonElement?): AllergenAnswer {
        val fields = element.fields()
        fields.only("state", "allergens")
        val allergens = fields["allergens"].list().map { Allergen.valueOf(it.string()) }
        val state = fields.text("state")
        if (state == LISTED) return AllergenAnswer.Listed(allergens.toSet())
        require(allergens.isEmpty()) { "Sobran alérgenos" }
        return when (state) {
            NONE_STATED -> AllergenAnswer.NoneStated
            UNCHECKED -> AllergenAnswer.Unchecked
            else -> throw IllegalArgumentException("Estado no previsto")
        }
    }

    /** La base guarda milisegundos: una fecha que no cabe en ellos no la ha escrito la app. */
    private fun date(text: String): Instant = Instant.parse(text).also { it.toEpochMilli() }

    private fun parse(bytes: ByteArray): JsonElement = json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true))

    private fun JsonElement?.fields(): JsonObject = requireNotNull(this as? JsonObject) { "Falta un objeto" }
    private fun JsonElement?.list(): JsonArray = requireNotNull(this as? JsonArray) { "Falta una lista" }
    private fun JsonElement?.string(): String =
        requireNotNull((this as? JsonPrimitive)?.takeIf { it.isString }) { "Falta un texto" }.content

    private fun JsonObject.text(field: String) = this[field].string()
    private fun JsonObject.optionalText(field: String) = if (this[field] is JsonNull) null else text(field)
    private fun JsonObject.int(field: String): Int {
        val value = requireNotNull((this[field] as? JsonPrimitive)?.takeIf { !it.isString }) { "Falta un número" }
        return requireNotNull(value.content.toIntOrNull()) { "Número no válido" }
    }

    /** Un campo desconocido se rechaza: no se pierde ningún dato sin decirlo. */
    private fun JsonObject.only(vararg names: String) = require(keys == names.toSet()) { "Campos no previstos" }

    private fun hashOf(bytes: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private const val LISTED = "LISTED"
    private const val NONE_STATED = "NONE_STATED"
    private const val UNCHECKED = "UNCHECKED"

    /** Calcula la huella de lo que se lee y no deja pasar de [limit]. */
    private class HashingInput(source: InputStream, private val limit: Long) : FilterInputStream(source) {
        private val digest = MessageDigest.getInstance("SHA-256")
        private var total = 0L

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) {
                digest.update(b, off, count)
                total += count
                if (total > limit) throw ZipException("Fichero demasiado grande")
            }
            return count
        }

        override fun skip(n: Long): Long = read(ByteArray(minOf(n, 8192L).toInt())).coerceAtLeast(0).toLong()
        override fun markSupported() = false

        /** Lee lo que quede. */
        fun finish() {
            val buffer = ByteArray(8192)
            do {
                val count = read(buffer)
            } while (count >= 0)
        }

        fun hash() = hex(digest.digest())
    }
}
