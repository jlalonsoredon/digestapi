package com.digestapi.capture

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import org.w3c.dom.Element

/** RF-019 y RF-020, sobre el manifiesto final, con lo que añaden las bibliotecas. */
class ManifestTest {
    private val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File(checkNotNull(System.getProperty("mergedManifest")))).documentElement
    private val application = manifest.getElementsByTagName("application").item(0) as Element

    @Test
    fun `solo pide los permisos previstos`() {
        val nodes = manifest.getElementsByTagName("uses-permission")
        val asked = (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:name") }.toSet()
        // ML Kit y los envíos necesitan ver el estado de la red. Para enviar con la app cerrada hace falta seguir despierto y arrancar con el
        // móvil. El último solo vale dentro de la propia app.
        assertEquals(
            setOf(
                "android.permission.CAMERA",
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.WAKE_LOCK",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                "com.digestapi.capture.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            ),
            asked,
        )
    }

    @Test
    fun `Android no copia los datos en la nube ni en otro móvil`() {
        assertEquals("false", application.getAttribute("android:allowBackup"))
        assertEquals("@xml/data_extraction_rules", application.getAttribute("android:dataExtractionRules"))
    }

    @Test
    fun `no permite conexiones sin cifrar`() =
        assertEquals("false", application.getAttribute("android:usesCleartextTraffic"))
}
