package com.digestapi.readingtest.readers

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit

/** ML Kit con el modelo latino incluido en la app. No se puede llamar desde el hilo principal. */
class MlKitReader : TextReader {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override val id = "mlkit"
    override val version = "com.google.mlkit:text-recognition:16.0.1"
    override val settings = "alfabeto=latino"

    override fun read(image: Bitmap): String =
        Tasks.await(recognizer.process(InputImage.fromBitmap(image, 0)), TIMEOUT_SECONDS, TimeUnit.SECONDS).text

    override fun close() = recognizer.close()

    private companion object {
        const val TIMEOUT_SECONDS = 120L
    }
}
