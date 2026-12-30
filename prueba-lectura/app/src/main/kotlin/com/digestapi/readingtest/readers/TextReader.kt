package com.digestapi.readingtest.readers

import android.graphics.Bitmap

/** Un lector de texto. Todos reciben el mismo recorte y devuelven el texto sin retocar. */
interface TextReader : AutoCloseable {
    /** Nombre de su carpeta en `lecturas/`. */
    val id: String
    val version: String

    /** Ajustes fijados antes de la primera lectura. */
    val settings: String

    fun read(image: Bitmap): String
}
