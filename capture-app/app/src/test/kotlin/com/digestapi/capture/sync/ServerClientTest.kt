package com.digestapi.capture.sync

import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.Ingredient
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ListItem
import com.digestapi.capture.domain.OutgoingChange
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.Product
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.RemoteDoubt
import com.digestapi.capture.domain.ServerProduct
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Version
import com.digestapi.capture.domain.VersionPhoto
import com.digestapi.capture.domain.Withdrawal
import com.digestapi.capture.storage.VersionContent
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Instant
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/** Contrato `capture-api.md`, con un servidor propio en el ordenador. */
class ServerClientTest {
    private class Request(val line: String, val headers: List<String>, val body: ByteArray) {
        val text get() = body.toString(Charsets.UTF_8)
        fun header(name: String) = headers.firstOrNull { it.startsWith("$name: ") }?.substringAfter(": ")
    }

    private val key = checkNotNull(ServerKey.parse("dgc_inventada-para-la-prueba-4f2a"))
    private val at = Instant.parse("2027-01-02T10:00:00.123Z")
    private val bread = Barcode.restore("8412345678905")
    private val hash = "ab".repeat(32)
    private val requests = mutableListOf<Request>()
    private val servers = mutableListOf<ServerSocket>()

    @AfterTest
    fun stop() = servers.forEach { it.close() }

    private fun server(answer: (Request) -> String?): String {
        val socket = ServerSocket(0, 10, InetAddress.getLoopbackAddress()).also { servers += it }
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use {
                        val input = it.getInputStream().buffered()
                        fun line() = buildString {
                            while (true) {
                                val next = input.read()
                                if (next < 0 || next == '\n'.code) break
                                if (next != '\r'.code) append(next.toChar())
                            }
                        }
                        val lines = generateSequence { line() }.takeWhile { line -> line.isNotEmpty() }.toList()
                        val size = lines.firstOrNull { h -> h.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
                        val request = Request(lines.first(), lines.drop(1), input.readNBytes(size))
                        synchronized(requests) { requests += request }
                        answer(request)?.let { text -> it.getOutputStream().write(text.toByteArray()) }
                    }
                }
            }
        }
        return "http://127.0.0.1:${socket.localPort}"
    }

    private fun response(status: Int, body: String = "", vararg headers: String) =
        (listOf("HTTP/1.1 $status X", "Content-Length: ${body.toByteArray().size}", "Connection: close") + headers).joinToString("\r\n") +
            "\r\n\r\n" + body

    private fun client(answer: (Request) -> String?) = ServerClient(server(answer), "0.1", limitMillis = 5_000)
    private fun json(text: String) = Json.parseToJsonElement(text)

    private fun version(number: Int = 1, reason: Reason = Reason.FIRST) = Version(
        bread, number, "Pan", "", "Harina «fina», sal", listOf(ListItem("Harina «fina»", 0), ListItem("sal", 1)),
        AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.GLUTEN)), AllergenAnswer.NoneStated, listOf(VersionPhoto("a.jpg", hash)), reason, "Ana", at, "t1",
    )

    private val content = VersionContent(version(), emptyList())

    private fun send(change: Change, content: VersionContent? = null, photo: (VersionPhoto) -> ByteArray = { byteArrayOf(1, 2, 3) }, answer: (Request) -> String?) =
        runBlocking { client(answer).send(key, OutgoingChange("c1", 1, change), content, photo) }

    private fun sendVersion(status: Int, body: String = "", vararg headers: String) =
        send(Change.VersionAdded(bread, 1), content) { response(status, body, *headers) }

    @Test
    fun `comprueba la clave sin ponerla en la dirección`() = runBlocking {
        assertEquals(Reply.Ok(Unit), client { response(204) }.checkKey(key))
        val request = requests.single()
        assertEquals("GET /v1/capture/session HTTP/1.1", request.line)
        assertTrue("Authorization: Bearer ${key.value}" in request.headers)
        assertTrue("User-Agent: Digestapi/0.1" in request.headers)
        assertEquals(Reply.KeyRefused, client { response(401, """{"error":"invalid_key"}""") }.checkKey(key))
        assertEquals(Reply.WrongKeyType, client { response(403, """{"error":"wrong_key_type"}""") }.checkKey(key))
        assertEquals(Reply.Failed(ProblemKind.TOO_MANY), client { response(429, """{"error":"too_many_requests"}""") }.checkKey(key))
        // Un 200 puede ser la página de entrada de una wifi.
        listOf(200, 302, 403, 500).forEach { assertEquals(Reply.Failed(ProblemKind.SERVER), client { _ -> response(it) }.checkKey(key), "$it") }
    }

    @Test
    fun `nunca sigue una redirección, que se llevaría la clave`() = runBlocking {
        val other = server { response(204) }
        assertEquals(Reply.Failed(ProblemKind.SERVER), client { response(302, "", "Location: $other/") }.checkKey(key))
        assertEquals(1, requests.size)
    }

    @Test
    fun `solo acepta direcciones cifradas, salvo la del propio aparato`() {
        listOf("http://example.com", "ftp://example.com", "example.com", "http://127.0.0.1.example.com").forEach {
            assertFailsWith<IllegalArgumentException>(it) { ServerClient(it, "0.1") }
        }
        listOf("https://example.com", "https://example.com/", "http://localhost:8787").forEach { ServerClient(it, "0.1") }
    }

    @Test
    fun `manda la versión con el formato del contrato`() {
        val doubt = AllergenCheck(bread, 2, Allergen.SOY, "raro", "Ana", at)
        val second = VersionContent(version(2, Reason.ERROR_FIXED), listOf(doubt))
        assertEquals(
            SendResult.Applied,
            send(Change.VersionAdded(bread, 2), second) { response(200, """{"result":"applied","number":2}""") },
        )
        val request = requests.single()
        assertEquals("POST /v1/capture/changes HTTP/1.1", request.line)
        assertTrue(request.headers.any { it.startsWith("Content-Type: application/json") })
        assertEquals(
            json(
                """{"changeId":"c1","type":"version","barcode":"8412345678905","baseNumber":1,
                "version":{"name":"Pan","brand":"","text":"Harina «fina», sal","items":[{"text":"Harina «fina»","level":0},{"text":"sal","level":1}],
                "contains":{"state":"listed","allergens":["GLUTEN","MILK"]},"traces":{"state":"none_stated","allergens":[]},
                "photos":["$hash"],"reason":"ERROR_FIXED","reviewer":"Ana","approvedAt":"2027-01-02T10:00:00.123Z","tableVersion":"t1"},
                "accepted":[{"allergen":"SOY","synonym":"raro"}]}""",
            ),
            json(request.text),
        )
    }

    @Test
    fun `manda los demás cambios con el formato del contrato`() {
        mapOf(
            Change.Withdrawn(bread, Withdrawal(at, "Ya no se vende")) to
                """"type":"withdraw","barcode":"8412345678905","reason":"Ya no se vende","at":"2027-01-02T10:00:00.123Z"""",
            Change.Recovered(bread) to """"type":"recover","barcode":"8412345678905"""",
            Change.SynonymSaved(Synonym("Lacto", "en:milk", at)) to
                """"type":"synonym","name":"Lacto","ingredientId":"en:milk","at":"2027-01-02T10:00:00.123Z"""",
            Change.SynonymUndone("lacto") to """"type":"undo_synonym","name":"lacto"""",
            Change.Checked(AllergenCheck(bread, 1, Allergen.MILK, "lacto", "Ana", at)) to
                """"type":"check","barcode":"8412345678905","version":1,"allergen":"MILK","synonym":"lacto","reviewer":"Ana","at":"2027-01-02T10:00:00.123Z"""",
        ).forEach { (change, fields) ->
            assertEquals(SendResult.Applied, send(change) { response(200, """{"result":"applied"}""") })
            assertEquals(json("""{"changeId":"c1",$fields}"""), json(requests.last().text))
        }
    }

    @Test
    fun `sube las fotos que faltan y repite el mismo cambio`() {
        val result = send(Change.VersionAdded(bread, 1), content) {
            when {
                it.line.startsWith("PUT") -> response(204)
                requests.size == 1 -> response(409, """{"error":"missing_photo","photos":["$hash"]}""")
                else -> response(200, """{"result":"applied","number":1}""")
            }
        }
        assertEquals(SendResult.Applied, result)
        assertEquals(listOf("POST", "PUT", "POST"), requests.map { it.line.substringBefore(' ') })
        assertEquals("PUT /v1/capture/photos/$hash HTTP/1.1", requests[1].line)
        assertTrue("Content-Type: image/jpeg" in requests[1].headers)
        assertEquals(listOf<Byte>(1, 2, 3), requests[1].body.toList())
        assertEquals(requests[0].text, requests[2].text)
    }

    @Test
    fun `si una foto no llega, el cambio sigue pendiente`() {
        val missing = response(409, """{"error":"missing_photo","photos":["$hash"]}""")
        fun upload(answer: String) = send(Change.VersionAdded(bread, 1), content) { if (it.line.startsWith("PUT")) answer else missing }
        assertEquals(SendResult.Failed(ProblemKind.SERVER), upload(response(500)))
        assertEquals(SendResult.KeyRefused, upload(response(401)))
        assertEquals(SendResult.Rejected("La foto no es la que se aprobó"), upload(response(422, """{"error":"rejected","field":"photo","reason":"La foto no es la que se aprobó"}""")))
        // Subida, pero el servidor sigue sin encontrarla: no se queda dando vueltas.
        requests.clear()
        assertEquals(SendResult.Failed(ProblemKind.PHOTO_MISSING), upload(response(204)))
        assertEquals(3, requests.size)
        val unreadable = send(Change.VersionAdded(bread, 1), content, { throw IOException("no está") }) { missing }
        assertEquals(SendResult.Failed(ProblemKind.PHOTO_MISSING), unreadable)
        val unknown = send(Change.VersionAdded(bread, 1), content) { response(409, """{"error":"missing_photo","photos":["${"cd".repeat(32)}"]}""") }
        assertEquals(SendResult.Failed(ProblemKind.PHOTO_MISSING), unknown)
    }

    @Test
    fun `cada respuesta del contrato tiene su resultado`() {
        assertEquals(SendResult.NewerVersion(3), sendVersion(409, """{"error":"newer_version","number":3}"""))
        assertEquals(SendResult.ServerWithdrawn, sendVersion(409, """{"error":"withdrawn","number":3}"""))
        assertEquals(SendResult.SynonymTaken("en:salt"), sendVersion(409, """{"error":"synonym_taken","ingredientId":"en:salt"}"""))
        assertEquals(SendResult.Rejected("Falta el nombre"), sendVersion(422, """{"error":"rejected","field":"name","reason":"Falta el nombre"}"""))
        assertEquals(SendResult.Rejected(""), sendVersion(400, """{"error":"invalid_request"}"""))
        assertEquals(SendResult.KeyRefused, sendVersion(401, """{"error":"invalid_key"}"""))
        assertEquals(SendResult.KeyRefused, sendVersion(403, """{"error":"wrong_key_type"}"""))
        assertEquals(SendResult.Failed(ProblemKind.TOO_MANY), sendVersion(429, """{"error":"too_many_requests"}""", "Retry-After: 30"))
        listOf(404, 500, 503).forEach { assertEquals(SendResult.Failed(ProblemKind.SERVER), sendVersion(it, """{"error":"x"}"""), "$it") }
    }

    @Test
    fun `lo que no se entiende nunca cuenta como enviado`() {
        listOf("", "<html>", "[]", "{}", """{"result":"otra cosa"}""", """{"result":1}""").forEach {
            assertEquals(SendResult.Failed(ProblemKind.SERVER), sendVersion(200, it), it)
        }
        listOf("", "<html>", """{"error":"otro"}""", """{"error":"newer_version"}""").forEach {
            assertEquals(SendResult.Failed(ProblemKind.SERVER), sendVersion(409, it), it)
        }
    }

    private val stored = """{"barcode":"8412345678905","status":"under_review","withdrawnAt":null,"withdrawnReason":null,"versions":[
        {"number":1,"name":"Pan","brand":"","text":"sal","items":[{"text":"sal","level":0}],"contains":{"state":"listed","allergens":["MILK"]},
        "traces":{"state":"none_stated","allergens":[]},"photos":["$hash"],"reason":"FIRST","reviewer":"Ana","approvedAt":"2027-01-02T10:00:00.123Z",
        "tableVersion":"t1","futuro":1}],"doubts":[{"version":1,"allergen":"SOY","synonym":"raro"}],
        "checks":[{"version":1,"allergen":"EGG","synonym":"otro","reviewer":"Bea","at":"2027-01-02T10:00:00.123Z"}]}"""

    private fun lookup(status: Int, body: String) = runBlocking { client { response(status, body) }.lookup(key, bread) }

    @Test
    fun `trae un producto entero, con el código fuera de la dirección`() {
        val version = Version(
            bread, 1, "Pan", "", "sal", listOf(ListItem("sal", 0)), AllergenAnswer.Listed(setOf(Allergen.MILK)), AllergenAnswer.NoneStated,
            listOf(VersionPhoto("", hash)), Reason.FIRST, "Ana", at, "t1",
        )
        val expected = ServerProduct(Product(listOf(version)), listOf(AllergenCheck(bread, 1, Allergen.EGG, "otro", "Bea", at)))
        assertEquals(Reply.Ok(expected), lookup(200, stored))
        assertEquals("POST /v1/capture/products/lookup HTTP/1.1", requests.single().line)
        assertEquals(json("""{"barcode":"8412345678905"}"""), json(requests.single().text))
        val withdrawn = stored.replace(""""withdrawnAt":null,"withdrawnReason":null""", """"withdrawnAt":"2027-01-02T10:00:00.123Z","withdrawnReason":"x"""")
        assertEquals(Withdrawal(at, "x"), (lookup(200, withdrawn) as Reply.Ok).value?.product?.withdrawal)
    }

    @Test
    fun `solo no está si el servidor lo dice`() {
        assertEquals(Reply.Ok(null), lookup(404, """{"error":"not_found"}"""))
        assertEquals(Reply.KeyRefused, lookup(401, """{"error":"invalid_key"}"""))
        listOf(404 to "", 404 to """{"error":"unknown_route"}""", 500 to "", 200 to "", 200 to "{}", 200 to "[]").forEach { (status, body) ->
            assertEquals(Reply.Failed(ProblemKind.SERVER), lookup(status, body), "$status $body")
        }
        listOf("\"MILK\"" to "\"OTRO\"", "\"number\":1" to "\"number\":2", "\"FIRST\"" to "\"X\"", "2027-01-02T" to "ayer", "listed" to "x", "8412345678905" to "96385074")
            .forEach { (from, to) -> assertEquals(Reply.Failed(ProblemKind.SERVER), lookup(200, stored.replace(from, to)), to) }
    }

    private val rows = """{"tableVersion":"2","license":"ODbL-1.0","attribution":"x","synonyms":[{"name":"otro","ingredientId":"en:milk"}],
        "newIngredients":[{"id":"digestapi:1","name":"raro","names":["raro"],"classified":false,"allergens":{"state":"unchecked","list":[]}}],
        "catalog":[{"id":"en:milk","name":"Leche","names":["Lacto","Leche"],"classified":true,"allergens":{"state":"linked","list":["MILK"]}},
        {"id":"en:salt","name":"Sal","names":["Sal"],"classified":true,"allergens":{"state":"none_linked","list":[]}}]}"""

    private fun table(status: Int, body: String, etag: String? = null) = runBlocking { client { response(status, body, "ETag: \"2\"") }.table(etag) }

    @Test
    fun `la tabla se baja sin clave y los nuevos no cuentan como reconocidos`() {
        val found = (table(200, rows) as Reply.Ok).value
        val table = IngredientTable.parse(checkNotNull(found).tsv)
        assertEquals("\"2\"", found.etag)
        assertEquals(listOf("2", 2), listOf(table.version, table.size))
        assertEquals(Ingredient("en:milk", "Leche", setOf(Allergen.MILK)), table.recognize("lacto"))
        assertEquals(listOf(null, null), listOf(table.recognize("raro"), table.recognize("otro")))
        assertEquals("GET /v1/ingredients/download HTTP/1.1", requests.single().line)
        assertEquals(null, requests.single().header("Authorization"))
    }

    @Test
    fun `sin cambios no se baja, y una dañada se rechaza`() {
        assertEquals(Reply.Ok(null), table(304, "", "\"2\""))
        assertEquals("\"2\"", requests.single().header("If-None-Match"))
        listOf("", "{}", rows.dropLast(9), rows.replace("\"MILK\"", "\"OTRO\""), rows.replace("\"2\"", "\"\""), rows.replace("\"Sal\"]", "\"\"]"), rows.replace("linked\",\"list\":[\"MILK\"]", "unchecked\",\"list\":[]"))
            .forEach { assertEquals(Reply.Failed(ProblemKind.SERVER), table(200, it), it) }
    }

    @Test
    fun `lee los sinónimos y los productos por revisar`() = runBlocking {
        val synonyms = """{"synonyms":[{"name":"Otro","ingredientId":"en:milk","at":"2027-01-02T10:00:00.123Z"}]}"""
        assertEquals(Reply.Ok(listOf(Synonym("Otro", "en:milk", at))), client { response(200, synonyms) }.synonyms(key))
        assertEquals("GET /v1/capture/synonyms HTTP/1.1", requests.single().line)
        val doubts = """{"products":[{"barcode":"8412345678905","name":"Pan","version":1,"doubts":[
            {"allergen":"SOY","synonym":"a","ingredient":"A"},{"allergen":"SOY","synonym":"b","ingredient":"B"}]}]}"""
        assertEquals(Reply.Ok(listOf(RemoteDoubt(bread, "Pan", setOf(Allergen.SOY)))), client { response(200, doubts) }.doubts(key))
        assertEquals(Reply.Failed(ProblemKind.SERVER), client { response(200, "{}") }.synonyms(key))
        assertEquals(Reply.Failed(ProblemKind.SERVER), client { response(200, doubts.replace("SOY", "X")) }.doubts(key))
        assertEquals(Reply.KeyRefused, client { response(401, """{"error":"invalid_key"}""") }.doubts(key))
    }

    @Test
    fun `trae una foto tal cual`() = runBlocking {
        assertEquals(listOf<Byte>(65, 66), (client { response(200, "AB", "Content-Type: image/jpeg") }.photo(key, hash) as Reply.Ok).value.toList())
        assertEquals("GET /v1/capture/photos/$hash HTTP/1.1", requests.single().line)
        assertEquals(Reply.Failed(ProblemKind.SERVER), client { response(404, """{"error":"not_found"}""") }.photo(key, hash))
    }

    @Test
    fun `sin servidor, o si no contesta, falla la red`() = runBlocking {
        val closed = ServerSocket(0).use { it.localPort }
        assertEquals(Reply.Failed(ProblemKind.NETWORK), ServerClient("http://127.0.0.1:$closed", "0.1").checkKey(key))
        val silent = server { Thread.sleep(3_000).let { null } }
        val start = System.nanoTime()
        assertEquals(Reply.Failed(ProblemKind.NETWORK), ServerClient(silent, "0.1", limitMillis = 300).checkKey(key))
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
    }

    @Test
    fun `una clave mal pegada no llega a salir`() {
        listOf("", "  ", "corta", "con espacios en medio de la clave", "dgc_con\nsalto-de-linea-dentro", "dgc_ñandú-que-no-es-una-clave").forEach {
            assertNull(ServerKey.parse(it), it)
        }
        assertEquals("dgc_inventada-para-la-prueba-4f2a", ServerKey.parse("  dgc_inventada-para-la-prueba-4f2a\n")?.value)
    }
}
