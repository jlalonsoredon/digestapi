package com.digestapi.capture.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import com.digestapi.capture.domain.CropArea
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class StoredPhoto(val file: String, val sha256: String)

/** Fotos privadas de la app. La entera se guarda como sale de la cámara; el recorte, derecho y sin sus datos añadidos. */
class PhotoStore(private val folder: File, private val open: (File) -> OutputStream = { it.outputStream() }) {
    fun newFile(): File = file("${UUID.randomUUID()}.jpg").also { folder.mkdirs() }

    fun file(name: String): File {
        require(NAME.matches(name)) { "Nombre de foto no válido" }
        return File(folder, name)
    }

    fun delete(name: String) {
        file(name).delete()
    }

    /** Foto entera y derecha, reducida para verla en pantalla. */
    fun preview(name: String, maxSide: Int): Bitmap = crop(name, CropArea.FULL, maxSide)

    /** Recorte derecho. Con [maxSide] se reduce, sin bajar de esa medida. */
    fun crop(name: String, area: CropArea, maxSide: Int? = null): Bitmap {
        val source = file(name)
        val degrees = ExifInterface(source).rotationDegrees
        val decoder = BitmapRegionDecoder.newInstance(source.path)
        val region = try {
            val rect = sensorArea(area, degrees).toPixels(decoder.width, decoder.height)
            val options = BitmapFactory.Options()
            if (maxSide != null) options.inSampleSize = Integer.highestOneBit(max(1, max(rect.width(), rect.height()) / maxSide))
            decoder.decodeRegion(rect, options) ?: throw IOException("No se puede leer la foto")
        } finally {
            decoder.recycle()
        }
        if (degrees == 0) return region
        return Bitmap.createBitmap(region, 0, 0, region.width, region.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    }

    fun copy(name: String): String = file(name).inputStream().use { receive(it) }

    /** Guarda [content] tal cual y devuelve el nombre del fichero. */
    fun receive(content: InputStream): String {
        val target = newFile()
        write(target) { content.copyTo(it) }
        return target.name
    }

    fun saveCrop(name: String, area: CropArea): StoredPhoto {
        val target = newFile()
        if (area == CropArea.FULL && hasOnlyImage(file(name))) {
            // Ya es un recorte de la app: guardarlo otra vez como JPEG le quitaría calidad.
            write(target) { out -> file(name).inputStream().use { it.copyTo(out) } }
        } else {
            val image = crop(name, area)
            write(target) { if (!image.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) throw IOException("No se puede guardar la foto") }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(target.readBytes())
        return StoredPhoto(target.name, digest.joinToString("") { "%02x".format(it) })
    }

    /** El fichero aparece entero o no aparece. */
    private fun write(target: File, content: (OutputStream) -> Unit) {
        val partial = File(folder, target.name.replace(".jpg", ".tmp"))
        try {
            open(partial).use(content)
            if (!partial.renameTo(target)) throw IOException("No se puede guardar la foto")
        } finally {
            partial.delete()
        }
    }

    /** Si es un JPEG sin nada más que la imagen: ni datos de la cámara ni bloques añadidos detrás. Ante la duda, no. */
    private fun hasOnlyImage(photo: File): Boolean {
        val bytes = photo.readBytes()
        fun at(index: Int) = bytes.getOrElse(index) { 0 }.toInt() and 0xFF
        if (at(0) != 0xFF || at(1) != 0xD8 || at(bytes.size - 2) != 0xFF || at(bytes.size - 1) != 0xD9) return false
        var index = 2
        while (at(index) == 0xFF && at(index + 1) != START_OF_SCAN) {
            val marker = at(index + 1)
            val extra = marker in APP_SEGMENTS && marker != JFIF && marker != COLOR_PROFILE
            if (extra || marker == COMMENT) return false
            index += 2 + (at(index + 2) shl 8) + at(index + 3)
        }
        return at(index) == 0xFF && at(index + 1) == START_OF_SCAN
    }

    /** Limpia lo que dejó una captura cortada a la mitad. */
    fun removeUnused(used: Set<String>) {
        folder.listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
    }

    /** La cámara guarda la foto como la ve el sensor y anota cuánto hay que girarla. */
    private fun sensorArea(area: CropArea, degrees: Int) = with(area) {
        when (degrees) {
            90 -> CropArea(top, 1 - right, bottom, 1 - left)
            180 -> CropArea(1 - right, 1 - bottom, 1 - left, 1 - top)
            270 -> CropArea(1 - bottom, left, 1 - top, right)
            else -> area
        }
    }

    private fun CropArea.toPixels(width: Int, height: Int): Rect {
        val x = (left * width).roundToInt().coerceAtMost(width - 1)
        val y = (top * height).roundToInt().coerceAtMost(height - 1)
        return Rect(x, y, (right * width).roundToInt().coerceAtLeast(x + 1), (bottom * height).roundToInt().coerceAtLeast(y + 1))
    }

    private companion object {
        const val QUALITY = 95
        const val START_OF_SCAN = 0xDA
        const val COMMENT = 0xFE
        const val JFIF = 0xE0
        const val COLOR_PROFILE = 0xE2
        val APP_SEGMENTS = 0xE0..0xEF
        val NAME = Regex("[0-9a-f-]{36}\\.jpg")
    }
}
