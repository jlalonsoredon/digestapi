package com.digestapi.capture.sync

import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.storage.VersionContent
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Cliente del contrato `capture-api.md`. No sigue redirecciones: se llevarían la clave a otro sitio. */
class ServerClient(address: String, private val version: String, private val limitMillis: Long = 60_000) : Server {
    private val base = address.trimEnd('/')

    /** Aparte de quien pregunta: si no contesta a tiempo, se sigue sin esperar a que se cierre la conexión. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        val uri = URI(base)
        val local = uri.scheme == "http" && uri.host in LOCAL
        require(uri.host != null && (uri.scheme == "https" || local)) { "La dirección del servidor tiene que ir cifrada" }
    }

    private class Response(val status: Int, val body: ByteArray, val etag: String?) {
        val json: JsonObject? by lazy {
            try {
                Json.parseToJsonElement(body.toString(Charsets.UTF_8)) as? JsonObject
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        val error get() = text("error")

        fun text(field: String) = (json?.get(field) as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun int(field: String) = (json?.get(field) as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
        fun texts(field: String) = (json?.get(field) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    }

    override suspend fun checkKey(key: ServerKey): Reply<Unit> {
        val response = request(key, "GET", "capture/session") ?: return Reply.Failed(ProblemKind.NETWORK)
        return if (response.status == HttpURLConnection.HTTP_NO_CONTENT) Reply.Ok(Unit) else response.refusal()
    }

    override suspend fun lookup(key: ServerKey, barcode: Barcode): Reply<ServerProduct?> {
        val body = buildJsonObject { put("barcode", barcode.value) }.toString().toByteArray()
        val response = request(key, "POST", "capture/products/lookup", body, JSON, minOf(limitMillis, LOOKUP_MILLIS)) ?: return Reply.Failed(ProblemKind.NETWORK)
        return when {
            response.status == HttpURLConnection.HTTP_OK -> response.json?.let { productFrom(it, barcode) }?.let { Reply.Ok(it) } ?: response.refusal()
            response.status == HttpURLConnection.HTTP_NOT_FOUND && response.error == "not_found" -> Reply.Ok(null)
            else -> response.refusal()
        }
    }

    override suspend fun photo(key: ServerKey, sha256: String): Reply<ByteArray> {
        val response = request(key, "GET", "capture/photos/$sha256") ?: return Reply.Failed(ProblemKind.NETWORK)
        return if (response.status == HttpURLConnection.HTTP_OK) Reply.Ok(response.body) else response.refusal()
    }

    override suspend fun table(etag: String?): Reply<TableDownload?> {
        val response = request(null, "GET", "ingredients/download", etag = etag) ?: return Reply.Failed(ProblemKind.NETWORK)
        return when (response.status) {
            HttpURLConnection.HTTP_OK -> withContext(Dispatchers.Default) {
                response.json?.let { tableFrom(it) }?.let { Reply.Ok(TableDownload(it, response.etag)) } ?: response.refusal()
            }
            HttpURLConnection.HTTP_NOT_MODIFIED -> Reply.Ok(null)
            else -> response.refusal()
        }
    }

    override suspend fun synonyms(key: ServerKey) = list(key, "synonyms", ::synonymsFrom)

    override suspend fun doubts(key: ServerKey) = list(key, "doubts", ::doubtsFrom)

    private suspend fun <T> list(key: ServerKey, path: String, read: (JsonObject) -> List<T>?): Reply<List<T>> {
        val response = request(key, "GET", "capture/$path") ?: return Reply.Failed(ProblemKind.NETWORK)
        val found = if (response.status == HttpURLConnection.HTTP_OK) response.json?.let(read) else null
        return if (found == null) response.refusal() else Reply.Ok(found)
    }

    private fun Response.refusal(): Reply<Nothing> = when {
        status == HttpURLConnection.HTTP_UNAUTHORIZED -> Reply.KeyRefused
        error == "wrong_key_type" -> Reply.WrongKeyType
        status == TOO_MANY -> Reply.Failed(ProblemKind.TOO_MANY)
        else -> Reply.Failed(ProblemKind.SERVER)
    }

    override suspend fun send(key: ServerKey, item: OutgoingChange, content: VersionContent?, photo: (VersionPhoto) -> ByteArray): SendResult {
        val body = item.toJson(content).toString().toByteArray()
        suspend fun post() = request(key, "POST", "capture/changes", body, JSON)
        val first = post() ?: return NO_NETWORK
        if (first.error != MISSING_PHOTO) return first.result()
        val missing = first.texts("photos").map { hash -> content?.version?.photos?.find { it.sha256 == hash } ?: return PHOTO_MISSING }
        missing.forEach { found ->
            val bytes = try {
                photo(found)
            } catch (_: IOException) {
                return PHOTO_MISSING
            }
            val stored = request(key, "PUT", "capture/photos/${found.sha256}", bytes, "image/jpeg") ?: return NO_NETWORK
            if (stored.status != HttpURLConnection.HTTP_NO_CONTENT) return stored.result()
        }
        return post()?.result() ?: NO_NETWORK
    }

    private fun Response.result(): SendResult {
        val unknown = SendResult.Failed(ProblemKind.SERVER)
        return when (status) {
            HttpURLConnection.HTTP_OK -> if (text("result") == "applied") SendResult.Applied else unknown
            HttpURLConnection.HTTP_CONFLICT -> when (error) {
                MISSING_PHOTO -> PHOTO_MISSING
                "newer_version" -> int("number")?.let(SendResult::NewerVersion)
                "withdrawn" -> SendResult.ServerWithdrawn
                "synonym_taken" -> text("ingredientId")?.let(SendResult::SynonymTaken)
                else -> null
            } ?: unknown
            UNPROCESSABLE, HttpURLConnection.HTTP_BAD_REQUEST -> SendResult.Rejected(text("reason").orEmpty())
            else -> when (val refusal = refusal()) {
                Reply.KeyRefused, Reply.WrongKeyType -> SendResult.KeyRefused
                is Reply.Failed -> SendResult.Failed(refusal.kind)
                is Reply.Ok -> unknown
            }
        }
    }

    /** Nulo si no hay red o no contesta a tiempo. */
    private suspend fun request(
        key: ServerKey?,
        method: String,
        path: String,
        body: ByteArray? = null,
        type: String? = null,
        limit: Long = limitMillis,
        etag: String? = null,
    ): Response? {
        val open = AtomicReference<HttpURLConnection>()
        val answer = scope.async {
            try {
                val connection = URI("$base/v1/$path").toURL().openConnection() as HttpURLConnection
                open.set(connection)
                try {
                    connection.requestMethod = method
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.connectTimeout = limit.toInt()
                    connection.readTimeout = limit.toInt()
                    connection.setRequestProperty("User-Agent", "Digestapi/$version")
                    if (key != null) connection.setRequestProperty("Authorization", "Bearer ${key.value}")
                    if (etag != null) connection.setRequestProperty("If-None-Match", etag)
                    if (body != null) {
                        connection.doOutput = true
                        connection.setRequestProperty("Content-Type", type)
                        connection.outputStream.use { it.write(body) }
                    }
                    val status = connection.responseCode
                    val stream = if (status < HttpURLConnection.HTTP_BAD_REQUEST) connection.inputStream else connection.errorStream
                    Response(status, stream?.use { it.readBytes() } ?: ByteArray(0), connection.getHeaderField("ETag"))
                } finally {
                    connection.disconnect()
                }
            } catch (_: IOException) {
                null
            }
        }
        try {
            return withTimeoutOrNull(limit) { answer.await() }
        } finally {
            if (!answer.isCompleted) {
                answer.cancel()
                scope.async { open.get()?.disconnect() }
            }
        }
    }

    private companion object {
        /** El propio aparato: solo para probar con un servidor local. */
        val LOCAL = setOf("localhost", "127.0.0.1")
        const val LOOKUP_MILLIS = 5_000L
        const val JSON = "application/json; charset=utf-8"
        const val TOO_MANY = 429
        const val UNPROCESSABLE = 422
        const val MISSING_PHOTO = "missing_photo"
        val NO_NETWORK = SendResult.Failed(ProblemKind.NETWORK)
        val PHOTO_MISSING = SendResult.Failed(ProblemKind.PHOTO_MISSING)
    }
}

private fun OutgoingChange.toJson(content: VersionContent?) = buildJsonObject {
    put("changeId", id)
    when (val change = change) {
        is Change.VersionAdded -> {
            val (version, accepted) = checkNotNull(content) { "Falta la versión" }
            put("type", "version")
            put("barcode", change.barcode.value)
            put("baseNumber", (change.number - 1).takeIf { it > 0 })
            put("version", version.toJson())
            put(
                "accepted",
                JsonArray(
                    accepted.map {
                        buildJsonObject {
                            put("allergen", it.allergen.name)
                            put("synonym", it.synonym)
                        }
                    },
                ),
            )
        }
        is Change.Withdrawn -> {
            put("type", "withdraw")
            put("barcode", change.barcode.value)
            put("reason", change.withdrawal.reason)
            put("at", "${change.withdrawal.at}")
        }
        is Change.Recovered -> {
            put("type", "recover")
            put("barcode", change.barcode.value)
        }
        is Change.SynonymSaved -> {
            put("type", "synonym")
            put("name", change.synonym.originalName)
            put("ingredientId", change.synonym.ingredientId)
            put("at", "${change.synonym.createdAt}")
        }
        is Change.SynonymUndone -> {
            put("type", "undo_synonym")
            put("name", change.name)
        }
        is Change.Checked -> with(change.check) {
            put("type", "check")
            put("barcode", barcode.value)
            put("version", version)
            put("allergen", allergen.name)
            put("synonym", synonym)
            put("reviewer", reviewer)
            put("at", "$at")
        }
    }
}

private fun Version.toJson() = buildJsonObject {
    put("name", name)
    put("brand", brand)
    put("text", text)
    put(
        "items",
        JsonArray(
            items.map {
                buildJsonObject {
                    put("text", it.text)
                    put("level", it.level)
                }
            },
        ),
    )
    putAnswer("contains", contains)
    putAnswer("traces", traces)
    put("photos", JsonArray(photos.map { JsonPrimitive(it.sha256) }))
    put("reason", reason.name)
    put("reviewer", reviewer)
    put("approvedAt", "$approvedAt")
    put("tableVersion", tableVersion)
}

private fun JsonObjectBuilder.putAnswer(name: String, answer: AllergenAnswer) {
    val (state, allergens) = when (answer) {
        is AllergenAnswer.Listed -> "listed" to answer.allergens.sorted()
        AllergenAnswer.NoneStated -> "none_stated" to emptyList()
        AllergenAnswer.Unchecked -> "unchecked" to emptyList()
    }
    put(
        name,
        buildJsonObject {
            put("state", state)
            put("allergens", JsonArray(allergens.map { JsonPrimitive(it.name) }))
        },
    )
}
