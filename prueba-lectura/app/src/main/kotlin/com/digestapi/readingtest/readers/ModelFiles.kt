package com.digestapi.readingtest.readers

import android.content.Context
import java.io.File

/** Copia un modelo incluido en la app a un fichero: los motores nativos necesitan una ruta. */
internal fun Context.modelFile(name: String): File {
    val target = File(noBackupFilesDir, "models/$name")
    if (!target.exists()) {
        target.parentFile!!.mkdirs()
        val partial = File(target.path + ".tmp")
        assets.open("models/$name").use { source -> partial.outputStream().use(source::copyTo) }
        check(partial.renameTo(target)) { "No se pudo copiar $name" }
    }
    return target
}
