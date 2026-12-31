package com.digestapi.capture.camera

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

/** Da un código cuando lo ve en el centro dos veces seguidas, para no quedarse con una lectura equivocada. */
class BarcodeAnalyzer(private val onCode: (code: String, upcE: Boolean) -> Unit) : ImageAnalysis.Analyzer, AutoCloseable {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
            .build(),
    )
    private var last: String? = null

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val media = image.image ?: return image.close()
        val degrees = image.imageInfo.rotationDegrees
        val sideways = degrees % 180 != 0
        val width = if (sideways) image.height else image.width
        val height = if (sideways) image.width else image.height
        scanner.process(InputImage.fromMediaImage(media, degrees))
            .addOnSuccessListener { found -> report(found.firstOrNull { it.isCentered(width, height) }) }
            .addOnCompleteListener { image.close() }
    }

    private fun report(found: Barcode?) {
        val code = found?.rawValue
        if (code != null && code == last) onCode(code, found.format == Barcode.FORMAT_UPC_E && code.length == UPC_E_LENGTH)
        last = code
    }

    private fun Barcode.isCentered(width: Int, height: Int): Boolean {
        val box = boundingBox ?: return false
        return box.exactCenterX() / width in 0.1f..0.9f && box.exactCenterY() / height in 0.25f..0.75f
    }

    override fun close() = scanner.close()

    private companion object {
        const val UPC_E_LENGTH = 8
    }
}
