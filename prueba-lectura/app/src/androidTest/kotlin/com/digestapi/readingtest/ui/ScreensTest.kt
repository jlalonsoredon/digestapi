package com.digestapi.readingtest.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.readingtest.readers.TestImages
import com.digestapi.readingtest.storage.FakeReader
import com.digestapi.readingtest.storage.LabelStore
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val root = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "pantallas")
    private val store = LabelStore(root)
    private val upright = TestImages.image("plana")

    @Before
    fun prepare() {
        root.deleteRecursively()
        File(root, "referencia").mkdirs()
        store.table.writeText("agua\t\n")
        val sideways = Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height, Matrix().apply { postRotate(90f) }, true)
        mapOf("01" to sideways, "02" to upright).forEach { (id, photo) ->
            store.photo(id).outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            store.text(id).writeText("INGREDIENTES: agua, leche\nCONTIENE: leche\nTRAZAS: no indica ninguno\n")
        }
    }

    @After
    fun clean() {
        root.deleteRecursively()
    }

    private fun start(labelCount: Int = 2) {
        val model = AppModel(store, labelCount) { listOf(FakeReader("inventado") { "agua, leche" }) }
        compose.setContent { ReadingTestApp(model) }
    }

    private fun openCrop(id: String) {
        compose.onNodeWithTag("etiqueta-$id").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("recorte"), 10_000)
    }

    private fun save(id: String): Bitmap {
        compose.onNodeWithText("Guardar").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("etiqueta-$id"), 10_000)
        return BitmapFactory.decodeFile(store.crop(id)!!.path)
    }

    @Test
    fun recortarLeerYVerElInforme() {
        start()
        compose.onNodeWithText("0 de 2 recortes").assertExists()
        compose.onNodeWithText("Leer todo").assertIsNotEnabled()
        openCrop("01")
        repeat(3) { compose.onNodeWithText("Girar").performClick() }
        val crop = save("01")
        assertEquals(upright.width * 0.8f, crop.width.toFloat(), 2f)
        assertEquals(upright.height * 0.8f, crop.height.toFloat(), 2f)
        compose.onNodeWithText("1 de 2 recortes").assertExists()
        openCrop("02")
        save("02")
        compose.onNodeWithText("Leer todo").assertIsEnabled().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Ver informe"), 10_000)
        compose.onNodeWithText("Ver informe").performClick()
        compose.waitUntilAtLeastOneExists(hasText("| inventado | 2/2 | 4/4 | 100,00 % |", substring = true), 10_000)
    }

    @Test
    fun arrastrarUnaEsquinaCambiaElRecorte() {
        start()
        openCrop("02")
        compose.onNodeWithTag("recorte").performTouchInput {
            swipe(Offset(width * 0.9f, height * 0.9f), Offset(width * 0.5f, height * 0.5f), 400)
        }
        val crop = save("02")
        assertTrue(crop.width < upright.width * 0.5f && crop.height < upright.height * 0.6f, "${crop.width}x${crop.height}")
    }

    @Test
    fun cancelarNoGuardaNada() {
        start()
        openCrop("02")
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("etiqueta-02"), 10_000)
        assertNull(store.crop("02"))
    }

    @Test
    fun noSePuedeLeerSiFaltanEtiquetas() {
        listOf("01", "02").forEach { id -> store.saveCrop(id) { upright.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        start(labelCount = 20)
        compose.onNodeWithText("Faltan 18 etiquetas en el móvil").assertExists()
        compose.onNodeWithText("Leer todo").assertIsNotEnabled()
    }
}
