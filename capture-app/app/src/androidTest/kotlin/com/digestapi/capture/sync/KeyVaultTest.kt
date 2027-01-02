package com.digestapi.capture.sync

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

/** Historia 6, criterios 1 y 3, y RF-021. */
class KeyVaultTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "clave")
    private val text = "dgc_inventada-para-la-prueba-4f2a"
    private val key = checkNotNull(ServerKey.parse(text))
    private val at = Instant.ofEpochMilli(5_000)

    @BeforeTest
    fun clean() {
        folder.deleteRecursively()
    }

    @AfterTest
    fun forget() = runBlocking { vault().clear() }

    private fun vault() = KeyVault(File(folder, "key"), "prueba")

    @Test
    fun seGuardaYSeLeeAlVolverAAbrir() = runBlocking {
        assertNull(vault().read())
        vault().save(key, at)
        val reopened = vault()
        assertEquals(text, reopened.read()?.value)
        assertEquals(KeyState.Saved("4f2a", at, refused = false), reopened.state.value)
    }

    @Test
    fun noApareceEnClaroEnNingunFicheroNiAlEscribirla() = runBlocking {
        val vault = vault().also { it.save(key, at) }
        val stored = folder.walk().filter { it.isFile }.toList()
        assertEquals(1, stored.size)
        val content = stored.single().readBytes().toString(Charsets.ISO_8859_1)
        listOf(text, "inventada", "4f2a").forEach { assertFalse(it in content, it) }
        listOf("$key", "${vault.state.value}", "$vault").forEach { assertFalse("inventada" in it, it) }
    }

    @Test
    fun dosGuardadosNoDejanElMismoContenido() = runBlocking {
        vault().save(key, at)
        val first = File(folder, "key").readBytes()
        vault().save(key, at)
        assertFalse(first.contentEquals(File(folder, "key").readBytes()))
    }

    @Test
    fun siElServidorLaRechazaQuedaMarcadaHastaPonerOtra() = runBlocking {
        vault().save(key, at)
        vault().refuse(key)
        val reopened = vault()
        assertNull(reopened.read())
        assertEquals(KeyState.Saved("4f2a", at, refused = true), reopened.state.value)
        // La respuesta llega tarde: ya hay otra clave.
        reopened.save(checkNotNull(ServerKey.parse("dgc_otra-clave-inventada-9999")), at)
        reopened.refuse(key)
        assertEquals("9999", reopened.read()?.ending)
    }

    @Test
    fun unFicheroDanadoEsComoNoTenerClave() = runBlocking {
        vault().save(key, at)
        val file = File(folder, "key")
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes.last() + 1).toByte()
        listOf(bytes, ByteArray(0), ByteArray(3)).forEach {
            file.writeBytes(it)
            val reopened = vault()
            assertNull(reopened.read())
            assertEquals(KeyState.Missing, reopened.state.value)
        }
    }
}
