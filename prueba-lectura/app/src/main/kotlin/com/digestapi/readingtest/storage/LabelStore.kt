package com.digestapi.readingtest.storage

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import org.json.JSONObject

data class StoredReading(
    val labelId: String,
    val reader: String,
    val version: String,
    val settings: String,
    val text: String?,
    val error: String?,
)

/** Ficheros de la prueba en la carpeta privada de la app, con los nombres de `data-model.md`. */
class LabelStore(private val root: File) {
    private val fingerprintFile = File(root, "huella.txt")
    private val readings = File(root, "lecturas")
    val table = File(root, "referencia/ingredientes.tsv")

    fun ids(): List<String> = root.list().orEmpty().filter { PHOTO.matches(it) }.map { it.take(2) }
        .filter { text(it).exists() }.sorted()

    fun photo(id: String) = File(root, "$id.jpg")

    fun text(id: String) = File(root, "$id.txt")

    fun crop(id: String): File? = cropFile(id).takeIf { it.exists() }

    fun saveCrop(id: String, write: (OutputStream) -> Unit) {
        check(!readingStarted()) { "Los recortes no se pueden cambiar después de leer" }
        save(cropFile(id), write)
    }

    fun reading(reader: String, id: String): StoredReading? {
        val file = readingFile(reader, id)
        if (!file.exists()) return null
        val json = JSONObject(file.readText())
        fun optional(name: String) = if (json.isNull(name)) null else json.getString(name)
        return StoredReading(
            id, reader, json.getString("version"), json.getString("ajustes"), optional("texto"), optional("error"),
        )
    }

    fun saveReading(reading: StoredReading) {
        val file = readingFile(reading.reader, reading.labelId)
        check(!file.exists()) { "La etiqueta ${reading.labelId} ya está leída con ${reading.reader}" }
        val json = JSONObject()
            .put("lector", reading.reader)
            .put("version", reading.version)
            .put("ajustes", reading.settings)
            .put("texto", reading.text ?: JSONObject.NULL)
            .put("error", reading.error ?: JSONObject.NULL)
        save(file) { it.write(json.toString(2).toByteArray()) }
    }

    fun readingStarted() = readings.walk().any { it.extension == "json" }

    /** Huella de los textos correctos, la tabla de ingredientes y los recortes. */
    fun fingerprint(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val files = ids().flatMap { listOf(text(it), cropFile(it)) } + table
        files.filter { it.exists() }.forEach {
            digest.update("${it.relativeTo(root).invariantSeparatorsPath}:${it.length()}:".toByteArray())
            digest.update(it.readBytes())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Se fija al empezar la primera lectura y ya no cambia. */
    fun fixFingerprint() {
        if (!fingerprintFile.exists()) save(fingerprintFile) { it.write(fingerprint().toByteArray()) }
    }

    fun unchanged() = fingerprintFile.exists() && fingerprintFile.readText() == fingerprint()

    fun saveReport(name: String, content: String) = save(File(root, name)) { it.write(content.toByteArray()) }

    fun reportLines(name: String): List<String> = File(root, name).takeIf { it.exists() }?.readLines().orEmpty()

    private fun cropFile(id: String) = File(root, "recortes/$id.png")

    private fun readingFile(reader: String, id: String) = File(readings, "$reader/$id.json")

    /** Escribe aparte y cambia el nombre al final: un fallo no deja un fichero a medias. */
    private fun save(target: File, write: (OutputStream) -> Unit) {
        target.parentFile!!.mkdirs()
        val partial = File(target.path + ".tmp")
        try {
            partial.outputStream().use(write)
            java.nio.file.Files.move(
                partial.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            partial.delete()
        }
    }

    private companion object {
        val PHOTO = Regex("\\d\\d\\.jpg")
    }
}
