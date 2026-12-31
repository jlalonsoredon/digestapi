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

    fun saveCrop(name: String, area: CropArea): StoredPhoto {
        val image = crop(name, area)
        val target = newFile()
        val partial = File(folder, target.name.replace(".jpg", ".tmp"))
        try {
            open(partial).use { if (!image.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) throw IOException("No se puede guardar la foto") }
            val digest = MessageDigest.getInstance("SHA-256").digest(partial.readBytes())
            if (!partial.renameTo(target)) throw IOException("No se puede guardar la foto")
            return StoredPhoto(target.name, digest.joinToString("") { "%02x".format(it) })
        } finally {
            partial.delete()
        }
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
        val NAME = Regex("[0-9a-f-]{36}\\.jpg")
    }
}
