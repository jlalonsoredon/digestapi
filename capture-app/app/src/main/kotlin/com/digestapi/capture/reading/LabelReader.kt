package com.digestapi.capture.reading

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException

/** Recorte que se lee. La imagen se carga solo si hay quien la lea. */
fun interface LabelPhoto {
    fun bitmap(): Bitmap
}

/** Lugar de una palabra, en píxeles del recorte. */
data class WordBox(val left: Int, val top: Int, val right: Int, val bottom: Int)

data class ReadWord(val text: String, val box: WordBox? = null)

data class ReadLine(val words: List<ReadWord>)

data class LabelReading(val lines: List<ReadLine>) {
    val text get() = lines.joinToString("\n") { line -> line.words.joinToString(" ") { it.text } }.trim()
}

/** Lee una etiqueta dentro del móvil. Se puede cambiar sin tocar el resto de la app. */
interface LabelReader {
    suspend fun read(photo: LabelPhoto): LabelReading
}

/** Texto leído, o nulo si no hay lector, falla o no encuentra nada. */
@Suppress("TooGenericExceptionCaught")
suspend fun LabelReader?.textOf(photo: LabelPhoto): String? = try {
    this?.read(photo)?.text?.ifBlank { null }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}
