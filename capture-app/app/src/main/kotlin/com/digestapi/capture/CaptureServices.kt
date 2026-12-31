package com.digestapi.capture

import android.app.Application
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.camera.DeviceCameras
import com.digestapi.capture.reading.LabelReader
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.PhotoStore
import java.io.File

class CaptureServices(val drafts: DraftStore, val photos: PhotoStore, val reader: LabelReader?, val cameras: Cameras)

class CaptureApplication : Application() {
    /** Sin lector hasta que lo elija la prueba de lectura: el texto se escribe a mano. */
    val services by lazy {
        CaptureServices(DraftStore(CaptureDatabase.open(this)), PhotoStore(File(filesDir, "photos")), reader = null, DeviceCameras())
    }
}
