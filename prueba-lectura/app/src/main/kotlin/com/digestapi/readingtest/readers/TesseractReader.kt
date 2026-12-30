package com.digestapi.readingtest.readers

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI

/** Tesseract con el modelo `best` de castellano y la segmentación automática, que es la normal del programa. */
class TesseractReader(context: Context) : TextReader {
    private val api = TessBaseAPI().apply {
        val data = context.modelFile("tessdata/spa.traineddata")
        check(init(data.parentFile!!.parent!!, "spa")) { "Tesseract no carga" }
        pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
    }

    override val id = "tesseract"
    override val version = "Tesseract ${api.version}, tessdata_best"
    override val settings = "idioma=spa segmentacion=auto"

    override fun read(image: Bitmap): String {
        api.setImage(image)
        return api.utF8Text.orEmpty().also { api.clear() }
    }

    override fun close() = api.recycle()
}
