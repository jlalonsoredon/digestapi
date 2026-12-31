package com.digestapi.capture.storage

import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.BackupException
import com.digestapi.capture.domain.BackupProblem
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.Reason
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Version
import com.digestapi.capture.ui.drawLabel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class BackupStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val table = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t")
    private val at = Instant.ofEpochMilli(50_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private lateinit var old: Phone
    private lateinit var new: Phone

    /** Una instalación de la app, con su base y sus fotos. */
    private inner class Phone(private val name: String, open: (File) -> OutputStream = { it.outputStream() }) {
        val folder = File(context.cacheDir, "fotos-$name").also { it.deleteRecursively() }
        val photos = PhotoStore(folder, open)
        val database = CaptureDatabase.open(context.also { it.deleteDatabase("$name.db") }, "$name.db")
        val drafts = DraftStore(database)
        val products = ProductStore(database, photos)
        val backups = BackupStore(database, photos)
        val synonyms = SynonymStore(database)

        fun close() {
            database.close()
            context.deleteDatabase("$name.db")
        }

        fun files() = folder.list().orEmpty().toSet()
        suspend fun hashes(barcode: Barcode) = products.versions(barcode).map { version -> version.photos.map { it.sha256 } }

        /** Sin los nombres de fichero, que son propios de cada móvil. */
        suspend fun data(barcode: Barcode) = products.versions(barcode).map { it.toString().replace(Regex("[0-9a-f-]{36}\\.jpg"), "foto") }

        suspend fun draft(barcode: Barcode, name: String): Draft {
            val file = photos.newFile().also { drawLabel(it) }
            return Draft.start(barcode, DraftPhoto(file.name, CropArea(0f, 0f, 0.5f, 1f)), Instant.EPOCH).named(name, "").editText("sal, raro")
                .also { drafts.save(it) }
        }

        suspend fun approve(barcode: Barcode, name: String, at: Long = 9_000) = approve(draft(barcode, name), at)

        suspend fun approve(draft: Draft, at: Long): Version {
            val ready = draft.confirm(Step.TEXT).confirm(Step.LIST)
                .answerContains(AllergenAnswer.Listed(setOf(Allergen.MILK, Allergen.EGG))).confirm(Step.CONTAINS)
                .answerTraces(AllergenAnswer.NoneStated).confirm(Step.TRACES).also { drafts.save(it) }
            return products.approve(ready, "Ana", Instant.ofEpochMilli(at), "t")
        }
    }

    private class Memory(var bytes: ByteArray = ByteArray(0), private val limit: Int = Int.MAX_VALUE) : BackupFile {
        var discarded = false

        override fun output(): OutputStream {
            val all = ByteArrayOutputStream()
            return object : FilterOutputStream(all) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (all.size() + len > limit) throw IOException("No queda espacio")
                    all.write(b, off, len)
                }

                override fun close() {
                    bytes = all.toByteArray()
                }
            }
        }

        override fun input(): InputStream = ByteArrayInputStream(bytes)
        override fun discard() {
            discarded = true
        }
    }

    @BeforeTest
    fun open() {
        old = Phone("viejo")
        new = Phone("nuevo")
    }

    @AfterTest
    fun close() {
        old.close()
        new.close()
    }

    private suspend fun Phone.saved() = Memory().also { backups.save(it, table, at) }

    @Test
    fun recuperarEnUnaAppVaciaDejaLoMismo() = runBlocking {
        val first = old.approve(bread, "Pan")
        old.approve(old.products.correct(first, Instant.EPOCH), 12_000)
        old.approve(soup, "Sopa")
        assertEquals(Restored(2, 0), new.backups.restore(old.saved(), at, table))
        listOf(bread, soup).forEach {
            assertEquals(old.data(it), new.data(it))
            assertEquals(old.hashes(it), new.hashes(it))
        }
        assertEquals(2, new.products.versions(bread).size)
        val used = new.products.photoFiles()
        assertEquals(used, new.files())
        assertEquals(3, used.size)
        new.products.versions(bread).flatMap { it.photos }.forEach { photo ->
            val original = old.products.versions(bread).flatMap { it.photos }.first { it.sha256 == photo.sha256 }
            assertTrue(new.photos.file(photo.file).readBytes().contentEquals(old.photos.file(original.file).readBytes()))
        }
    }

    @Test
    fun soloAnadeLoQueFalta() = runBlocking {
        old.approve(bread, "Pan de la copia")
        old.approve(soup, "Sopa")
        val mine = new.approve(bread, "Pan mío")
        assertEquals(Restored(1, 1), new.backups.restore(old.saved(), at, table))
        assertEquals(listOf(mine), new.products.versions(bread))
        assertEquals("Sopa", new.products.versions(soup).single().name)
        assertEquals(new.products.photoFiles(), new.files())
        assertEquals(2, new.products.approvedCount.first())
    }

    @Test
    fun recuperarDosVecesNoCambiaNada() = runBlocking {
        old.approve(bread, "Pan")
        val copy = old.saved()
        new.backups.restore(copy, at, table)
        val before = new.products.versions(bread) to new.files()
        assertEquals(Restored(0, 1), new.backups.restore(copy, at, table))
        assertEquals(before, new.products.versions(bread) to new.files())
    }

    @Test
    fun unArchivoDanadoNoCambiaNada() = runBlocking {
        old.approve(bread, "Pan")
        old.approve(soup, "Sopa")
        val good = old.saved().bytes
        val mine = new.approve(bread, "Pan mío")
        val files = new.files()
        listOf(good.copyOf(good.size / 2), "hola".toByteArray(), ByteArray(0)).forEach { bytes ->
            assertEquals(BackupProblem.DAMAGED, assertFailsWith<BackupException> { new.backups.restore(Memory(bytes), at, table) }.problem)
        }
        assertEquals(listOf(mine), new.products.versions(bread))
        assertEquals(emptyList(), new.products.versions(soup))
        assertEquals(files, new.files())
    }

    @Test
    fun siNoCabenLasFotosNoQuedaNada() = runBlocking {
        old.approve(bread, "Pan")
        old.approve(soup, "Sopa")
        val copy = old.saved()
        var opened = 0
        val full = Phone("lleno") { if (++opened > 1) throw IOException("No queda espacio") else it.outputStream() }
        try {
            assertFailsWith<IOException> { full.backups.restore(copy, at, table) }
            assertEquals(emptySet(), full.files())
            assertEquals(0, full.products.approvedCount.first())
        } finally {
            full.close()
        }
    }

    @Test
    fun laCopiaCuentaCuandoTermina() = runBlocking {
        old.approve(bread, "Pan")
        assertNull(old.backups.lastBackup.first())
        assertEquals(listOf(Instant.ofEpochMilli(9_000)), old.backups.approvals.first())
        val file = Memory()
        assertEquals(1, old.backups.save(file, table, at))
        assertEquals(at, old.backups.lastBackup.first())
        assertEquals(false, file.discarded)
    }

    @Test
    fun unaCopiaQueFallaNoCuentaYSeQuita() = runBlocking {
        old.approve(bread, "Pan")
        val cut = Memory(limit = 2_000)
        assertFailsWith<IOException> { old.backups.save(cut, table, at) }
        assertTrue(cut.discarded)
        assertNull(old.backups.lastBackup.first())
    }

    @Test
    fun seVuelveALeerLoGuardado() = runBlocking {
        old.approve(bread, "Pan")
        val lying = object : BackupFile {
            var discarded = false
            override fun output(): OutputStream = ByteArrayOutputStream()
            override fun input(): InputStream = ByteArrayInputStream(ByteArray(10))
            override fun discard() {
                discarded = true
            }
        }
        assertFailsWith<IOException> { old.backups.save(lying, table, at) }
        assertTrue(lying.discarded)
        assertNull(old.backups.lastBackup.first())
    }

    @Test
    fun losBorradoresNoEntran() = runBlocking {
        old.approve(bread, "Pan")
        old.draft(soup, "Sopa")
        assertEquals(Restored(1, 0), new.backups.restore(old.saved(), at, table))
        assertNull(new.drafts.find(soup))
    }

    @Test
    fun trasRecuperarEnUnaAppVaciaLoRecuperadoYaTieneCopia() = runBlocking {
        old.approve(bread, "Pan")
        val copy = old.saved()
        new.backups.restore(copy, Instant.ofEpochMilli(90_000), table)
        assertEquals(at, new.backups.lastBackup.first())
    }

    @Test
    fun siHabiaProductosPropiosLaCopiaRecuperadaNoCuentaComoSuya() = runBlocking {
        old.approve(bread, "Pan")
        new.approve(soup, "Sopa")
        new.backups.restore(old.saved(), at, table)
        assertNull(new.backups.lastBackup.first())
    }

    @Test
    fun unBorradorDelMismoProductoPasaASerVersionNueva() = runBlocking {
        old.approve(bread, "Pan")
        val draft = new.draft(bread, "Pan a medias")
        new.backups.restore(old.saved(), at, table)
        val kept = checkNotNull(new.drafts.find(bread))
        assertEquals(Reason.LABEL_CHANGED to 1, kept.reason to kept.baseVersion)
        assertEquals(draft.continuing(1), kept)
        assertEquals(draft.photos to draft.text, kept.photos to kept.text)
        assertEquals(2, new.approve(kept, 60_000).number)
        assertEquals("Pan", new.products.versions(bread).first().name)
    }

    private val soy = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t\nen:soya\t1\tSoja\tSOY")
    private val rare = Synonym("Raro", "en:soya", at)
    private fun check(barcode: Barcode) = AllergenCheck(barcode, 1, Allergen.SOY, "raro", "Ana", at)

    private suspend fun Phone.link(synonym: Synonym) = synonyms.save(synonym, soy)

    @Test
    fun recuperaLosSinonimosYSusRevisiones() = runBlocking {
        old.approve(bread, "Pan")
        old.approve(soup, "Sopa")
        old.link(rare)
        old.synonyms.confirm(listOf(check(bread)))
        assertEquals(Restored(2, 0, synonyms = 1), new.backups.restore(old.saved(), at, soy))
        assertEquals(listOf(rare), new.synonyms.synonyms.first())
        assertEquals(listOf(check(bread)), new.synonyms.checks.first())
        assertEquals(Restored(0, 2), new.backups.restore(old.saved(), at, soy))
    }

    @Test
    fun siUnSinonimoNoCoincideValeElDelMovil() = runBlocking {
        old.approve(bread, "Pan")
        old.link(rare)
        old.synonyms.confirm(listOf(check(bread)))
        val mine = Synonym("raro", "en:salt", Instant.EPOCH)
        new.link(mine)
        assertEquals(Restored(1, 0, conflicts = listOf("Raro")), new.backups.restore(old.saved(), at, soy))
        assertEquals(listOf(mine), new.synonyms.synonyms.first())
        assertEquals(emptyList(), new.synonyms.checks.first())
    }

    @Test
    fun siLaTablaYaLoReconoceComoOtroValeLaTabla() = runBlocking {
        old.approve(bread, "Pan")
        old.link(rare)
        val table = IngredientTable.parse("#version\tt2\nen:salt\t1\tSal\t\nen:salt\t0\tRaro\t\nen:soya\t1\tSoja\tSOY")
        assertEquals(Restored(1, 0, conflicts = listOf("Raro")), new.backups.restore(old.saved(), at, table))
        assertEquals(emptyList(), new.synonyms.synonyms.first())
    }

    @Test
    fun loQueYaEstabaNoRecibeRevisiones() = runBlocking {
        old.approve(bread, "Pan")
        old.link(rare)
        old.synonyms.confirm(listOf(check(bread)))
        new.approve(bread, "Pan mío")
        assertEquals(Restored(0, 1, synonyms = 1), new.backups.restore(old.saved(), at, soy))
        assertEquals(emptyList(), new.synonyms.checks.first())
    }

    @Test
    fun unSinonimoRecuperadoTambienCambiaLosBorradores() = runBlocking {
        old.approve(bread, "Pan")
        old.link(rare)
        val reviewed = new.draft(soup, "Sopa").confirm(Step.TEXT).confirm(Step.LIST).also { new.drafts.save(it) }
        new.backups.restore(old.saved(), at, soy)
        assertEquals(setOf(Step.TEXT), checkNotNull(new.drafts.find(soup)).confirmed)
        assertEquals(reviewed.items, new.drafts.find(soup)?.items)
    }
}
