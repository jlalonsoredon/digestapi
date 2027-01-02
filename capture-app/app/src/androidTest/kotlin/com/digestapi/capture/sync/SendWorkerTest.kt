package com.digestapi.capture.sync

import android.content.Context
import android.net.NetworkCapabilities
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.digestapi.capture.domain.AllergenAnswer
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.ChangeState
import com.digestapi.capture.domain.CropArea
import com.digestapi.capture.domain.Draft
import com.digestapi.capture.domain.DraftPhoto
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.domain.ProblemKind
import com.digestapi.capture.domain.SendResult
import com.digestapi.capture.domain.Step
import com.digestapi.capture.domain.confirmList
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.OutgoingStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.ui.drawLabel
import java.io.File
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Historia 1, criterios 1 a 5 y 9, e historia 6, criterios 2 y 3. */
class SendWorkerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "envio")
    private val table = IngredientTable.parse("#version\tt\nen:salt\t1\tSal\t")
    private val at = Instant.ofEpochMilli(5_000)
    private val bread = Barcode.restore("8412345678905")
    private val soup = Barcode.restore("96385074")
    private val key = checkNotNull(ServerKey.parse("dgc_inventada-para-la-prueba-4f2a"))
    private val server = FakeServer()
    private lateinit var database: CaptureDatabase
    private lateinit var products: ProductStore
    private lateinit var outgoing: OutgoingStore
    private lateinit var photos: PhotoStore
    private lateinit var keys: KeyVault
    private lateinit var sender: Sender

    @BeforeTest
    fun open() {
        folder.deleteRecursively()
        context.deleteDatabase("envio.db")
        database = CaptureDatabase.open(context, "envio.db")
        photos = PhotoStore(File(folder, "fotos"))
        products = ProductStore(database, photos)
        outgoing = OutgoingStore(database)
        keys = KeyVault(File(folder, "key"), "prueba-envio")
        sender = Sender(outgoing, keys, server, photos) { at }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context, Configuration.Builder().setMinimumLoggingLevel(Log.ERROR).setExecutor(SynchronousExecutor()).build(),
        )
    }

    @AfterTest
    fun close() = runBlocking {
        keys.clear()
        database.close()
        context.deleteDatabase("envio.db")
        Unit
    }

    private suspend fun approve(barcode: Barcode, name: String = "Pan") {
        val draft = Draft.start(barcode, DraftPhoto(photos.newFile().also { drawLabel(it) }.name, CropArea.FULL), Instant.EPOCH).named(name, "")
            .editText("sal").confirm(Step.TEXT).confirmList(table).answerContains(AllergenAnswer.Unchecked).confirm(Step.CONTAINS)
            .answerTraces(AllergenAnswer.Unchecked).confirm(Step.TRACES)
        DraftStore(database).save(draft)
        products.approve(draft, "Ana", at, "t", emptyList())
    }

    private suspend fun work(): ListenableWorker.Result = TestListenableWorkerBuilder<SendWorker>(context).setWorkerFactory(
        object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                SendWorker(appContext, workerParameters, sender)
        },
    ).build().doWork()

    private suspend fun queued() = outgoing.changes.first()

    @Test
    fun conClaveEnviaTodoEnOrdenConSuContenidoYSusFotos() = runBlocking {
        approve(bread)
        approve(soup, "Sopa")
        products.withdraw(bread, "x", at)
        keys.save(key, at)
        val ids = queued().map { it.id }
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(ids, server.sent.map { it.id })
        assertEquals(listOf("Pan", "Sopa"), server.contents.map { it.version.name })
        assertEquals(products.versions(bread).single().photos.single().sha256, server.photoHashes.first())
        assertEquals(emptyList(), queued())
    }

    @Test
    fun sinClaveNoSaleNadaYNadaSePierde() = runBlocking {
        approve(bread)
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(0, server.sent.size)
        assertEquals(1, queued().size)
    }

    @Test
    fun unaClaveAnuladaParaLosEnviosHastaPonerOtra() = runBlocking {
        approve(bread)
        approve(soup)
        keys.save(key, at)
        server.results += SendResult.KeyRefused
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(1, server.sent.size)
        assertEquals(listOf(ChangeState.PENDING to null, ChangeState.PENDING to null), queued().map { it.state to it.problem })
        assertEquals(true, (keys.state.value as KeyState.Saved).refused)
        work()
        assertEquals(1, server.sent.size)
        keys.save(key, at)
        work()
        assertEquals(emptyList(), queued())
    }

    @Test
    fun sinRedParaYLoReintentaConElMismoIdentificador() = runBlocking {
        approve(bread)
        approve(soup)
        keys.save(key, at)
        val ids = queued().map { it.id }
        server.results += SendResult.Failed(ProblemKind.NETWORK)
        assertEquals(ListenableWorker.Result.retry(), work())
        assertEquals(1, server.sent.size)
        assertEquals(ProblemKind.NETWORK, queued().first().problem?.kind)
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(listOf(ids[0], ids[0], ids[1]), server.sent.map { it.id })
    }

    @Test
    fun unFalloDelServidorNoDetieneLosDemasProductos() = runBlocking {
        approve(bread)
        approve(soup)
        keys.save(key, at)
        server.results += SendResult.Failed(ProblemKind.SERVER)
        assertEquals(ListenableWorker.Result.retry(), work())
        assertEquals(2, server.sent.size)
        assertEquals(ProblemKind.SERVER, queued().single().problem?.kind)
    }

    @Test
    fun loRechazadoNoSeRepiteSolo() = runBlocking {
        approve(bread)
        keys.save(key, at)
        server.results += SendResult.Rejected("Falta el nombre")
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(ListenableWorker.Result.success(), work())
        assertEquals(1, server.sent.size)
        assertEquals("Falta el nombre", queued().single().problem?.detail)
    }

    private fun scheduled() = WorkManager.getInstance(context).getWorkInfosForUniqueWork(SendSchedule.NAME).get().lastOrNull { !it.state.isFinished }

    @Test
    fun seProgramaConCualquierRedOSoloConWifi() {
        val schedule = SendSchedule(context)
        schedule.start(wifiOnly = false)
        val any = checkNotNull(scheduled())
        assertEquals(WorkInfo.State.ENQUEUED, any.state)
        assertEquals(NetworkType.CONNECTED, any.constraints.requiredNetworkType)
        assertNull(any.constraints.requiredNetworkRequest)
        schedule.start(wifiOnly = true)
        assertEquals(true, scheduled()?.constraints?.requiredNetworkRequest?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        assertEquals(1, WorkManager.getInstance(context).getWorkInfosForUniqueWork(SendSchedule.NAME).get().count { !it.state.isFinished })
    }

    @Test
    fun seProgramaSoloAlHaberAlgoNuevoAlPonerLaClaveOAlCambiarElAjuste() = runBlocking {
        val started = mutableListOf<Boolean>()
        val watching = launch { watchQueue(outgoing, keys) { started += it } }
        suspend fun count(expected: Int) {
            withTimeout(5_000) { while (started.size < expected) delay(20) }
            delay(150)
            assertEquals(expected, started.size)
        }
        try {
            approve(bread)
            count(0)
            keys.save(key, at)
            count(1)
            approve(soup)
            count(2)
            // Enviar quita cosas de la cola: eso no puede interrumpir el envío en marcha.
            sender.run()
            assertTrue(queued().isEmpty())
            count(2)
            products.withdraw(bread, "x", at)
            count(3)
            outgoing.setWifiOnly(true)
            count(4)
            assertEquals(listOf(false, false, false, true), started)
        } finally {
            watching.cancelAndJoin()
        }
    }
}
