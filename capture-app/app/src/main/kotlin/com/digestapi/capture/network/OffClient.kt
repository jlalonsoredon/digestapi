package com.digestapi.capture.network

import com.digestapi.capture.domain.Barcode
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Lo que se sabe de un código en Open Food Facts. Los textos solo se muestran: nunca se guardan. */
sealed interface OffResult {
    data class Present(val name: String?, val ingredients: String) : OffResult
    data object Absent : OffResult
    data object Unknown : OffResult
}

fun interface OffLookup {
    suspend fun lookup(barcode: Barcode): OffResult
}

/** Única conexión de la app, aparte de las métricas de ML Kit. Envía solo el código de barras y el nombre de la app. */
class OffClient(
    private val version: String,
    private val base: String = BASE,
    private val limitMillis: Long = 5_000,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) : OffLookup {
    /** Aparte de quien pregunta: si no contesta a tiempo, se sigue sin esperar a que se cierre la conexión. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recent = ArrayDeque<Long>()

    override suspend fun lookup(barcode: Barcode): OffResult {
        if (!allowed()) return OffResult.Unknown
        val open = AtomicReference<HttpURLConnection>()
        val answer = scope.async { fetch(URL("$base/api/v3/product/${barcode.value}?fields=$FIELDS"), open) }
        try {
            return withTimeoutOrNull(limitMillis) { answer.await() } ?: OffResult.Unknown
        } finally {
            if (!answer.isCompleted) {
                answer.cancel()
                scope.async { open.get()?.disconnect() }
            }
        }
    }

    /** El límite del servidor es de quince consultas por minuto. */
    private fun allowed(): Boolean = synchronized(recent) {
        val time = now()
        while (recent.isNotEmpty() && time - recent.first() >= MINUTE) recent.removeFirst()
        (recent.size < PER_MINUTE).also { if (it) recent.addLast(time) }
    }

    private fun fetch(first: URL, open: AtomicReference<HttpURLConnection>): OffResult = try {
        var url: URL? = first
        var result: OffResult? = null
        repeat(MAX_REDIRECTS + 1) {
            val current = url
            if (result == null && current != null) {
                val connection = (current.openConnection() as HttpURLConnection).also(open::set)
                try {
                    connection.prepare()
                    if (connection.responseCode in REDIRECTS) url = connection.nextOnSameServer() else result = connection.result()
                } finally {
                    connection.disconnect()
                }
            }
        }
        result ?: OffResult.Unknown
    } catch (_: IOException) {
        OffResult.Unknown
    } catch (_: IllegalArgumentException) {
        OffResult.Unknown
    }

    private fun HttpURLConnection.prepare() {
        instanceFollowRedirects = false
        useCaches = false
        connectTimeout = limitMillis.toInt()
        readTimeout = limitMillis.toInt()
        setRequestProperty("User-Agent", "Digestapi/$version")
    }

    private fun HttpURLConnection.nextOnSameServer(): URL? {
        val target = URI(url.toString()).resolve(getHeaderField("Location") ?: return null).toURL()
        return target.takeIf { it.protocol == url.protocol && it.host == url.host && it.port == url.port }
    }

    private fun HttpURLConnection.result(): OffResult = when (responseCode) {
        HttpURLConnection.HTTP_OK -> parse(inputStream.bufferedReader().use { it.readText() })
        HttpURLConnection.HTTP_NOT_FOUND -> OffResult.Absent
        else -> OffResult.Unknown
    }

    private fun parse(body: String): OffResult = try {
        val product = (Json.parseToJsonElement(body) as? JsonObject)?.get("product") as? JsonObject
        if (product == null) {
            OffResult.Unknown
        } else {
            val ingredients = product.text("ingredients_text_es") ?: product.text("ingredients_text")
            if (ingredients == null) OffResult.Absent
            else OffResult.Present(product.text("product_name_es") ?: product.text("product_name"), ingredients)
        }
    } catch (_: SerializationException) {
        OffResult.Unknown
    } catch (_: IllegalArgumentException) {
        OffResult.Unknown
    }

    /** Nulo si falta o está vacío. Si no es un texto, la respuesta no se entiende. */
    private fun JsonObject.text(field: String): String? {
        val value: JsonElement = get(field) ?: return null
        if (value is JsonNull) return null
        require(value is JsonPrimitive && value.isString) { "$field no es un texto" }
        return value.content.trim().ifEmpty { null }
    }

    companion object {
        const val BASE = "https://world.openfoodfacts.org"
        private const val FIELDS = "code,product_name,product_name_es,ingredients_text,ingredients_text_es"
        private const val PER_MINUTE = 15
        private const val MINUTE = 60_000L
        private const val MAX_REDIRECTS = 3
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
