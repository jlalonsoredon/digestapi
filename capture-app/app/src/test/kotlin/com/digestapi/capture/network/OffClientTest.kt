package com.digestapi.capture.network

import com.digestapi.capture.domain.Barcode
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Contrato `open-food-facts.md`, con un servidor propio en el ordenador. */
class OffClientTest {
    private val barcode = Barcode.restore("8412345678905")
    private val requests = mutableListOf<String>()
    private val servers = mutableListOf<ServerSocket>()

    @AfterTest
    fun stop() = servers.forEach { it.close() }

    /** Responde a cada petición con lo que diga [answer], que recibe su primera línea. */
    private fun server(answer: (String, Socket) -> String?): String {
        val socket = ServerSocket(0, 10, InetAddress.getLoopbackAddress()).also { servers += it }
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use {
                        val reader = it.getInputStream().bufferedReader()
                        val lines = generateSequence { reader.readLine() }.takeWhile { line -> line.isNotEmpty() }.toList()
                        synchronized(requests) { requests += lines.joinToString("\n") }
                        answer(lines.first(), it)?.let { text -> it.getOutputStream().write(text.toByteArray()) }
                    }
                }
            }
        }
        return "http://127.0.0.1:${socket.localPort}"
    }

    private fun response(status: Int, body: String = "", vararg headers: String) =
        (listOf("HTTP/1.1 $status X", "Content-Length: ${body.toByteArray().size}", "Connection: close") + headers).joinToString("\r\n") +
            "\r\n\r\n" + body

    private fun lookup(status: Int = 200, body: String = "") = lookup(server { _, _ -> response(status, body) })
    private fun lookup(base: String, limit: Long = 5_000) = runBlocking { OffClient("0.1", base, limit).lookup(barcode) }

    @Test
    fun `los tiene si hay ingredientes, con preferencia por el castellano`() {
        val body = """{"code":"1","product":{"product_name":"Cream","product_name_es":" Crema ","ingredients_text":"water","ingredients_text_es":"agua, sal"}}"""
        assertEquals(OffResult.Present("Crema", "agua, sal"), lookup(body = body))
        assertEquals(
            OffResult.Present("Cream", "water"),
            lookup(body = """{"product":{"product_name":"Cream","product_name_es":"","ingredients_text":"water","ingredients_text_es":" "}}"""),
        )
        assertEquals(OffResult.Present(null, "water"), lookup(body = """{"product":{"ingredients_text":"water"}}"""))
    }

    @Test
    fun `no los tiene si faltan los ingredientes o el producto`() {
        assertEquals(OffResult.Absent, lookup(body = """{"product":{"product_name":"Crema","ingredients_text":"  "}}"""))
        assertEquals(OffResult.Absent, lookup(body = """{"product":{"ingredients_text":null}}"""))
        assertEquals(OffResult.Absent, lookup(404, """{"status":"failure"}"""))
    }

    @Test
    fun `cualquier otra respuesta queda sin comprobar`() {
        listOf(400, 403, 429, 500, 503).forEach { assertEquals(OffResult.Unknown, lookup(it, """{"product":{}}"""), "$it") }
        listOf("", "<html>", "[]", "{}", """{"product":null}""", """{"product":"x"}""", """{"product":{"ingredients_text":["a"]}}""").forEach {
            assertEquals(OffResult.Unknown, lookup(body = it), it)
        }
    }

    @Test
    fun `sin servidor queda sin comprobar`() {
        val closed = ServerSocket(0).use { it.localPort }
        assertEquals(OffResult.Unknown, lookup("http://127.0.0.1:$closed"))
        assertEquals(OffResult.Unknown, lookup("http://servidor.invalid"))
    }

    @Test
    fun `no espera más del límite aunque vayan llegando datos`() {
        val slow = server { _, socket ->
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n".toByteArray())
            try {
                repeat(40) {
                    out.write(' '.code)
                    out.flush()
                    Thread.sleep(100)
                }
            } catch (_: IOException) {
                // La app ya ha colgado, que es lo que se espera.
            }
            null
        }
        val start = System.nanoTime()
        assertEquals(OffResult.Unknown, lookup(slow, limit = 400))
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1_500)
    }

    @Test
    fun `solo envía el código y el nombre de la app`() {
        lookup(404)
        val lines = requests.single().lines()
        assertEquals(
            "GET /api/v3/product/8412345678905?fields=code,product_name,product_name_es,ingredients_text,ingredients_text_es HTTP/1.1",
            lines.first(),
        )
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(": ") }
        assertEquals("Digestapi/0.1", headers["user-agent"])
        assertFalse("cookie" in headers || "referer" in headers || "accept-language" in headers, "$headers")
    }

    @Test
    fun `sigue una redirección dentro del mismo servidor`() {
        val base = server { line, _ ->
            if ("/otro" in line) response(200, """{"product":{"ingredients_text":"sal"}}""") else response(302, "", "Location: /otro")
        }
        assertEquals(OffResult.Present(null, "sal"), lookup(base))
    }

    @Test
    fun `no sigue una redirección a otro servidor ni sin fin`() {
        val other = server { _, _ -> response(200, """{"product":{"ingredients_text":"sal"}}""") }
        assertEquals(OffResult.Unknown, lookup(server { _, _ -> response(302, "", "Location: $other/x") }))
        assertEquals(1, requests.size)
        assertEquals(OffResult.Unknown, lookup(server { _, _ -> response(302, "", "Location: /mismo") }))
        assertTrue(requests.size < 8)
    }

    @Test
    fun `no pasa de quince consultas por minuto`() = runBlocking {
        var now = 0L
        val client = OffClient("0.1", server { _, _ -> response(404) }, now = { now })
        repeat(15) { assertEquals(OffResult.Absent, client.lookup(barcode)) }
        now = 59_999
        assertEquals(OffResult.Unknown, client.lookup(barcode))
        assertEquals(15, requests.size)
        now = 60_000
        assertEquals(OffResult.Absent, client.lookup(barcode))
    }

    @Test
    fun `la dirección de verdad va cifrada`() = assertEquals("https://world.openfoodfacts.org", OffClient.BASE)
}
