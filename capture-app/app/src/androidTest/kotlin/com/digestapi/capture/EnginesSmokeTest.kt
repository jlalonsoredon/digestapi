package com.digestapi.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

@Entity
data class Probe(@PrimaryKey val id: Int, val text: String)

@Dao
interface ProbeDao {
    @Insert
    suspend fun insert(probe: Probe)

    @Query("SELECT text FROM Probe WHERE id = :id")
    suspend fun text(id: Int): String?
}

@Database(entities = [Probe::class], version = 1, exportSchema = false)
abstract class ProbeDatabase : RoomDatabase() {
    abstract fun probes(): ProbeDao
}

/** Viabilidad: las dos piezas nuevas funcionan en Android. */
class EnginesSmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun roomGuardaYLee() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder<ProbeDatabase>(context).setDriver(BundledSQLiteDriver()).build()
        database.probes().insert(Probe(1, "azúcar"))
        assertEquals("azúcar", database.probes().text(1))
        database.close()
    }

    @Test
    fun mlKitLeeUnCodigo() {
        val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).build()
        BarcodeScanning.getClient(options).use { scanner ->
            val found = Tasks.await(scanner.process(InputImage.fromBitmap(ean13("8412345678905"), 0)), 30, TimeUnit.SECONDS)
            assertEquals(listOf("8412345678905"), found.map { it.rawValue })
        }
    }

    private fun ean13(code: String): Bitmap {
        val left = listOf("0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011", "0110111", "0001011")
        val parity = listOf("LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL", "LGGLGL")
        val right = left.map { bits -> bits.map { if (it == '0') '1' else '0' }.joinToString("") }
        val digits = code.map { it.digitToInt() }
        val bits = "101" +
            (1..6).joinToString("") { if (parity[digits[0]][it - 1] == 'L') left[digits[it]] else right[digits[it]].reversed() } +
            "01010" + (7..12).joinToString("") { right[digits[it]] } + "101"
        val image = Bitmap.createBitmap(bits.length * 6 + 200, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image).apply { drawColor(Color.WHITE) }
        val black = Paint().apply { color = Color.BLACK }
        bits.forEachIndexed { index, bit ->
            if (bit == '1') canvas.drawRect(100f + index * 6, 80f, 106f + index * 6, 320f, black)
        }
        return image
    }
}
