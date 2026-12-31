package com.digestapi.capture.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Contrato `backup-format.md`. */
class BackupTest {
    private val table = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t")
    private val at = Instant.parse("2026-12-31T10:00:00.123Z")
    private val images = listOf("una", "dos", "tres").map { it.repeat(50_000).toByteArray() }.associateBy(::sha)

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun photo(index: Int) = images.keys.elementAt(index).let { VersionPhoto("$it.jpg", it) }

    private fun version(code: String, number: Int, contains: AllergenAnswer, photos: List<VersionPhoto>, reason: Reason) = Version(
        Barcode.restore(code), number, "Pan «ñ» $number", if (number == 1) "" else "Marca", "sal, \"raro\"\n(otro)",
        listOf(ListItem("sal", 0), ListItem("raro", 0), ListItem("otro", 1)), contains, AllergenAnswer.Unchecked, photos, reason,
        "Ana", at.minusSeconds(100L - number), "t",
    )

    private val first = version("8412345678905", 1, AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.EGG)), listOf(photo(0), photo(1)), Reason.FIRST)
    private val backup = Backup(
        at,
        listOf(
            Product(listOf(first, version("8412345678905", 2, AllergenAnswer.NoneStated, listOf(photo(1)), Reason.ERROR_FIXED))),
            Product(listOf(version("96385074", 1, AllergenAnswer.Unchecked, listOf(photo(2)), Reason.FIRST)), Withdrawal(at, "Ya no existe")),
        ),
    )

    private fun written(backup: Backup = this.backup): ByteArray = ByteArrayOutputStream().also { out ->
        BackupFormat.write(out, backup, table) { ByteArrayInputStream(images.getValue(it.sha256)) }
    }.toByteArray()

    private fun entries(zip: ByteArray): LinkedHashMap<String, ByteArray> = ZipInputStream(ByteArrayInputStream(zip)).use { input ->
        generateSequence { input.nextEntry }.associateTo(linkedMapOf()) { it.name to input.readBytes() }
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
    }.toByteArray()

    private fun read(zip: ByteArray) = BackupFormat.read(ByteArrayInputStream(zip)) { _, _ -> }

    private fun problem(zip: ByteArray) = assertFailsWith<BackupException> { read(zip) }.problem

    /** Cambia los ficheros y rehace las huellas, para que solo falle lo que se prueba. */
    private fun changed(change: (MutableMap<String, ByteArray>) -> Unit): ByteArray {
        val files = entries(written())
        val before = files.mapValues { sha(it.value) }
        change(files)
        val manifest = before.entries.fold(files.getValue("manifest.json").decodeToString()) { text, (name, old) ->
            files[name]?.takeIf { name != "manifest.json" }?.let { text.replace("\"$name\": \"$old\"", "\"$name\": \"${sha(it)}\"") } ?: text
        }
        files["manifest.json"] = manifest.toByteArray()
        return zip(files)
    }

    private fun edited(name: String, old: String, new: String) = changed { files ->
        val text = files.getValue(name).decodeToString()
        assertTrue(old in text, "No está «$old» en $text")
        files[name] = text.replaceFirst(old, new).toByteArray()
    }

    @Test
    fun `se recupera todo lo guardado`() {
        val photos = mutableMapOf<String, ByteArray>()
        val read = BackupFormat.read(ByteArrayInputStream(written())) { sha256, content -> photos[sha256] = content.readBytes() }
        assertEquals(backup, read)
        assertEquals(images.keys, photos.keys)
        images.forEach { (sha256, bytes) -> assertContentEquals(bytes, photos[sha256]) }
    }

    @Test
    fun `lleva los ficheros del contrato y cada foto una vez`() {
        val files = entries(written())
        assertEquals(
            setOf("manifest.json", "products.json", "synonyms.json", "new-ingredients.json") + images.keys.map { "photos/$it.jpg" },
            files.keys,
        )
        val manifest = files.getValue("manifest.json").decodeToString()
        listOf("\"format\": \"digestapi-backup\"", "\"version\": 1", "2026-12-31T10:00:00.123Z", "\"products\": 2").forEach {
            assertTrue(it in manifest, "$it en $manifest")
        }
        val news = files.getValue("new-ingredients.json").decodeToString()
        assertTrue("raro" in news && "otro" in news && "96385074" in news && "\"sal\"" !in news, news)
    }

    @Test
    fun `da igual el orden de los ficheros y que no se lean las fotos`() {
        val reversed = entries(written()).entries.reversed().associate { it.key to it.value }
        assertEquals(backup, BackupFormat.read(ByteArrayInputStream(zip(reversed))) { _, _ -> })
    }

    @Test
    fun `no guarda una foto que no cuadra con su huella`() {
        assertFailsWith<IOException> { BackupFormat.write(ByteArrayOutputStream(), backup, table) { ByteArrayInputStream(ByteArray(3)) } }
    }

    @Test
    fun `rechaza lo que no es una copia`() {
        listOf(ByteArray(0), "hola".toByteArray(), zip(mapOf("nota.txt" to ByteArray(1))), zip(emptyMap())).forEach {
            assertEquals(BackupProblem.DAMAGED, problem(it))
        }
        assertEquals(BackupProblem.DAMAGED, problem(edited("manifest.json", "digestapi-backup", "otra")))
    }

    @Test
    fun `rechaza un archivo cortado`() {
        val whole = written()
        listOf(100, whole.size / 3, whole.size / 2).forEach { assertEquals(BackupProblem.DAMAGED, problem(whole.copyOf(it)), "$it") }
    }

    @Test
    fun `rechaza si falta un fichero, si sobra o si está vacío`() {
        val files = entries(written())
        files.keys.forEach { assertEquals(BackupProblem.DAMAGED, problem(zip(files - it)), it) }
        listOf("photos/../../x.jpg", "../x.jpg", "/x.jpg", "photos/x.jpg", "photos/", "otro.json", "photos/${"a".repeat(64)}.jpg").forEach {
            assertEquals(BackupProblem.DAMAGED, problem(zip(files + (it to ByteArray(1)))), it)
        }
    }

    @Test
    fun `rechaza si no cuadra una huella`() {
        val files = entries(written())
        (files.keys - "manifest.json").forEach { name ->
            val bytes = files.getValue(name).clone()
            bytes[bytes.lastIndex] = (bytes.last() + 1).toByte()
            assertEquals(BackupProblem.DAMAGED, problem(zip(files + (name to bytes))), name)
        }
    }

    @Test
    fun `una versión posterior pide actualizar, aunque traiga ficheros nuevos`() {
        val files = entries(written())
        val manifest = files.getValue("manifest.json").decodeToString().replace("\"version\": 1", "\"version\": 2")
        assertEquals(BackupProblem.TOO_NEW, problem(zip(files + ("manifest.json" to manifest.toByteArray()) + ("nuevo.json" to ByteArray(1)))))
        assertEquals(BackupProblem.DAMAGED, problem(edited("manifest.json", "\"version\": 1", "\"version\": 0")))
    }

    @Test
    fun `rechaza los datos que incumplen el modelo`() {
        listOf(
            "8412345678905" to "8412345678906",
            "8412345678905" to "2012345678900",
            "\"number\": 1" to "\"number\": 3",
            "\"number\": 1" to "\"number\": \"1\"",
            "Pan «ñ» 1" to " ",
            "\"FIRST\"" to "\"ERROR_FIXED\"",
            "\"FIRST\"" to "\"OTRO\"",
            "\"LISTED\"" to "\"NONE_STATED\"",
            "\"NONE_STATED\"" to "\"LISTED\"",
            "\"MILK\"" to "\"PIEDRA\"",
            "\"level\": 0" to "\"level\": -1",
            "\"reviewer\": \"Ana\"" to "\"reviewer\": \"\"",
            "2026-12-31T09:5" to "ayer",
            "\"tableVersion\"" to "\"desconocido\"",
            "\"withdrawnReason\": \"Ya no existe\"" to "\"withdrawnReason\": null",
            "96385074" to "8412345678905",
            "\"products\"" to "\"productos\"",
        ).forEach { (old, new) ->
            val name = if (old == "\"products\"") "manifest.json" else "products.json"
            assertEquals(BackupProblem.DAMAGED, problem(edited(name, old, new)), "$old -> $new")
        }
        assertEquals(BackupProblem.DAMAGED, problem(edited("manifest.json", "\"products\": 2", "\"products\": 3")))
        assertEquals(BackupProblem.DAMAGED, problem(changed { it["products.json"] = "[".toByteArray() }))
    }

    @Test
    fun `rechaza una foto que ningún producto usa`() {
        val sha256 = photo(1).sha256
        val text = entries(written()).getValue("products.json").decodeToString().replace(sha256, photo(0).sha256)
        assertEquals(BackupProblem.DAMAGED, problem(changed { it["products.json"] = text.toByteArray() }))
    }

    @Test
    fun `no pierde en silencio sinónimos que todavía no sabe guardar`() {
        assertEquals(BackupProblem.TOO_NEW, problem(edited("synonyms.json", "\"synonyms\": []", "\"synonyms\": [{\"name\": \"x\"}]")))
        assertEquals(BackupProblem.TOO_NEW, problem(edited("synonyms.json", "\"allergenChecks\": []", "\"allergenChecks\": [{}]")))
        assertEquals(BackupProblem.DAMAGED, problem(edited("synonyms.json", "\"synonyms\"", "\"otros\"")))
    }
}
