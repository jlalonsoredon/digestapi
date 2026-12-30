package com.digestapi.readingtest.readers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry

/** Imágenes de texto inventado, creadas con `scripts/make-paddle-reference.py`. */
object TestImages {
    private val assets get() = InstrumentationRegistry.getInstrumentation().context.assets

    fun image(name: String): Bitmap = assets.open("paddle/$name.png").use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false })!!
    }

    fun reference(name: String): List<TextLine> = assets.open("paddle/$name.tsv").bufferedReader().useLines { lines ->
        lines.map { line ->
            val (box, text) = line.split('\t', limit = 2)
            TextLine(box.split(',').map(String::toInt), text)
        }.toList()
    }

    fun blank(): Bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
}
