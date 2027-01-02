package com.digestapi.capture

import android.app.Application
import com.digestapi.capture.camera.Cameras
import com.digestapi.capture.camera.DeviceCameras
import com.digestapi.capture.domain.IngredientTable
import com.digestapi.capture.network.OffClient
import com.digestapi.capture.network.OffLookup
import com.digestapi.capture.reading.LabelReader
import com.digestapi.capture.storage.BackupStore
import com.digestapi.capture.storage.CaptureDatabase
import com.digestapi.capture.storage.DraftStore
import com.digestapi.capture.storage.OutgoingStore
import com.digestapi.capture.storage.PhotoStore
import com.digestapi.capture.storage.ProductStore
import com.digestapi.capture.storage.SynonymStore
import com.digestapi.capture.sync.Connection
import com.digestapi.capture.sync.KeyVault
import com.digestapi.capture.sync.NoServer
import com.digestapi.capture.sync.SendSchedule
import com.digestapi.capture.sync.Sender
import com.digestapi.capture.sync.Server
import com.digestapi.capture.sync.ServerClient
import com.digestapi.capture.sync.TableFile
import com.digestapi.capture.sync.connectionOf
import java.io.File
import kotlinx.coroutines.flow.Flow

class CaptureServices(
    val drafts: DraftStore,
    val products: ProductStore,
    val backups: BackupStore,
    val synonyms: SynonymStore,
    val photos: PhotoStore,
    val reader: LabelReader?,
    val cameras: Cameras,
    val off: OffLookup,
    val sync: SyncServices,
    val loadTable: () -> IngredientTable,
)

/** Lo que habla con nuestro servidor. */
class SyncServices(
    val outgoing: OutgoingStore,
    val keys: KeyVault,
    val server: Server,
    val sender: Sender,
    val connection: Flow<Connection>,
    val table: TableFile,
    val schedule: (wifiOnly: Boolean) -> Unit,
)

class CaptureApplication : Application() {
    /** Sin lector hasta que lo elija la prueba de lectura: el texto se escribe a mano. */
    val services by lazy {
        val database = CaptureDatabase.open(this)
        val photos = PhotoStore(File(filesDir, "photos"))
        val products = ProductStore(database, photos)
        val backups = BackupStore(database, photos)
        val outgoing = OutgoingStore(database)
        val keys = KeyVault(File(noBackupFilesDir, "server-key"))
        val server = if (BuildConfig.SERVER_URL.isEmpty()) NoServer else ServerClient(BuildConfig.SERVER_URL, BuildConfig.VERSION_NAME)
        val sync = SyncServices(
            outgoing, keys, server, Sender(outgoing, keys, server, photos), connectionOf(this), TableFile(File(filesDir, "ingredients-server")),
            SendSchedule(this)::start,
        )
        CaptureServices(
            DraftStore(database), products, backups, SynonymStore(database), photos, reader = null, DeviceCameras(), OffClient(BuildConfig.VERSION_NAME),
            sync,
        ) {
            IngredientTable.parse(assets.open("ingredients.tsv").bufferedReader().use { it.readText() })
        }
    }
}
