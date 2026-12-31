package com.digestapi.capture.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.CropArea
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoStoreTest {
    private val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "fotos-prueba")
    private val store = PhotoStore(folder)

    @BeforeTest
    fun clean() {
        folder.deleteRecursively()
    }

    /** Foto de 800 × 600 con un cuarto de cada color, como la guarda el sensor. */
    private fun photo(orientation: Int = ExifInterface.ORIENTATION_NORMAL): String {
        val image = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        colors.forEachIndexed { index, color ->
            val left = index % 2 * 400f
            val top = index / 2 * 300f
            canvas.drawRect(left, top, left + 400, top + 300, Paint().apply { this.color = color })
        }
        val file = store.newFile()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            setAttribute(ExifInterface.TAG_MODEL, "Móvil inventado")
            setLatLong(40.0, -3.0)
            saveAttributes()
        }
        return file.name
    }

    private fun assertColor(expected: Int, image: Bitmap, x: Int, y: Int) {
        val found = image.getPixel(x, y)
        val distance = abs(Color.red(expected) - Color.red(found)) + abs(Color.green(expected) - Color.green(found)) +
            abs(Color.blue(expected) - Color.blue(found))
        assertTrue(distance < 40, "Color ${Integer.toHexString(found)} en $x,$y")
    }

    @Test
    fun elRecorteConservaLaResolucion() {
        val crop = store.crop(photo(), CropArea(0.5f, 0f, 1f, 0.5f))
        assertEquals(400 to 300, crop.width to crop.height)
        assertColor(Color.GREEN, crop, 200, 150)
    }

    @Test
    fun elRecorteSeMideSobreLaFotoYaDerecha() {
        // Girada 90° a la derecha: arriba quedan azul y rojo.
        val right = store.crop(photo(ExifInterface.ORIENTATION_ROTATE_90), CropArea(0f, 0f, 1f, 0.5f))
        assertEquals(600 to 400, right.width to right.height)
        assertColor(Color.BLUE, right, 150, 200)
        assertColor(Color.RED, right, 450, 200)
        val left = store.crop(photo(ExifInterface.ORIENTATION_ROTATE_270), CropArea(0f, 0f, 0.5f, 0.5f))
        assertColor(Color.GREEN, left, 150, 200)
        val half = store.crop(photo(ExifInterface.ORIENTATION_ROTATE_180), CropArea(0f, 0f, 0.5f, 0.5f))
        assertColor(Color.YELLOW, half, 200, 150)
    }

    @Test
    fun laVistaPreviaEsPequenaYEstaDerecha() {
        val preview = store.preview(photo(ExifInterface.ORIENTATION_ROTATE_90), maxSide = 200)
        assertTrue(preview.width < preview.height && preview.height <= 400, "${preview.width} × ${preview.height}")
        assertColor(Color.BLUE, preview, preview.width / 4, preview.height / 4)
    }

    @Test
    fun elRecorteGuardadoNoLlevaLugarNiMovilYSuHuellaCuadra() {
        val stored = store.saveCrop(photo(), CropArea.FULL)
        val file = store.file(stored.file)
        val exif = ExifInterface(file)
        assertNull(exif.latLong)
        assertNull(exif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals(800, BitmapFactory.decodeFile(file.path).width)
        val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(hash, stored.sha256)
    }

    @Test
    fun borraSoloLoQueNadieUsa() {
        val used = photo()
        photo()
        File(folder, "a-medias.tmp").writeText("x")
        store.removeUnused(setOf(used))
        assertEquals(listOf(used), folder.list()?.toList())
    }

    @Test
    fun siNoSePuedeEscribirNoQuedaUnFicheroAMedias() {
        val name = photo()
        val failing = PhotoStore(folder) { file -> file.outputStream().also { it.write(1) }.use { throw IOException("Sin espacio") } }
        assertFailsWith<IOException> { failing.saveCrop(name, CropArea.FULL) }
        assertEquals(listOf(name), folder.list()?.toList())
    }

    @Test
    fun noSaleDeSuCarpeta() {
        assertFailsWith<IllegalArgumentException> { store.file("../otra.jpg") }
    }

    @Test
    fun unRecorteYaLimpioSeCopiaSinPerderCalidad() {
        val clean = store.saveCrop(photo(), CropArea(0f, 0f, 0.5f, 1f))
        val again = store.saveCrop(clean.file, CropArea.FULL)
        assertTrue(clean.file != again.file)
        assertEquals(clean.sha256, again.sha256)
    }

    @Test
    fun unaFotoEnteraConDatosNoSeCopiaTalCual() {
        val saved = store.saveCrop(photo(), CropArea.FULL)
        assertEquals(null, ExifInterface(store.file(saved.file)).getAttribute(ExifInterface.TAG_MODEL))
        assertEquals(null, ExifInterface(store.file(saved.file)).latLong)
    }

    @Test
    fun lasCopiasSonFicherosAparte() {
        val original = photo()
        val copy = store.copy(original)
        store.delete(copy)
        assertTrue(store.file(original).exists())
    }
}
