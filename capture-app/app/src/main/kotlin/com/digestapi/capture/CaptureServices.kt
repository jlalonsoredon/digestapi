package com.digestapi.capture

import android.app.Application
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.camera.DeviceCameras
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.network.OffClient
import com.digestapi.capture.network.OffLookup
import com.digestapi.capture.reading.LabelReader
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import java.io.File

class CaptureServices(
    val drafts: DraftStore,
    val products: ProductStore,
    val photos: PhotoStore,
    val reader: LabelReader?,
    val cameras: Cameras,
    val off: OffLookup,
    val loadTable: () -> IngredientTable,
)

class CaptureApplication : Application() {
    /** Sin lector hasta que lo elija la prueba de lectura: el texto se escribe a mano. */
    val services by lazy {
        val database = CaptureDatabase.open(this)
        val photos = PhotoStore(File(filesDir, "photos"))
        CaptureServices(DraftStore(database), ProductStore(database, photos), photos, reader = null, DeviceCameras(), OffClient(BuildConfig.VERSION_NAME)) {
            IngredientTable.parse(assets.open("ingredients.tsv").bufferedReader().use { it.readText() })
        }
    }
}
