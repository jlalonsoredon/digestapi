package com.digestapi.readingtest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManifestTest {
    private val manifest = File(checkNotNull(System.getProperty("mergedManifest"))).readText()

    @Test
    fun `el manifiesto es el de la app`() = assertTrue("com.digestapi.readingtest" in manifest)

    @Test
    fun `la app no pide permiso de Internet`() =
        assertFalse("android.permission.INTERNET" in manifest)
}
