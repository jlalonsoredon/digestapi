package com.digestapi.capture.storage

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/** Archivo elegido en el selector de Android. */
class UriBackupFile(private val resolver: ContentResolver, private val uri: Uri) : BackupFile {
    override fun output(): OutputStream = resolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException("No se puede escribir")

    override fun input(): InputStream = resolver.openInputStream(uri) ?: throw FileNotFoundException("No se puede leer")

    override fun discard() {
        // No todos los sitios dejan borrar. En ese caso la pantalla avisa de que el archivo no vale.
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (_: FileNotFoundException) {
            // Ya no está.
        } catch (_: RuntimeException) {
            // El sitio elegido no lo permite.
        }
    }
}
