package com.digestapi.capture.storage

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Allergen
import com.digestapi.capture.domain.AllergenCheck
import com.digestapi.capture.domain.Barcode
import com.digestapi.capture.domain.Change
import com.digestapi.capture.domain.Synonym
import com.digestapi.capture.domain.Withdrawal
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val name = "antigua.db"

    @BeforeTest
    @AfterTest
    fun clean() {
        context.deleteDatabase(name)
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    /** Base con el esquema guardado de una versión anterior. */
    private fun create(version: Int, vararg rows: String) {
        val path = "${CaptureDatabase::class.java.name}/$version.json"
        val schema = JSONObject(instrumentation.context.assets.open(path).bufferedReader().readText()).getJSONObject("database")
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        val connection = BundledSQLiteDriver().open(file.path)
        try {
            schema.getJSONArray("entities").objects().forEach { entity ->
                val table = entity.getString("tableName")
                connection.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                entity.optJSONArray("indices")?.objects()?.forEach { connection.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table)) }
            }
            val setup = schema.getJSONArray("setupQueries")
            repeat(setup.length()) { connection.execSQL(setup.getString(it)) }
            rows.forEach { connection.execSQL(it) }
            connection.execSQL("PRAGMA user_version = $version")
        } finally {
            connection.close()
        }
    }

    @Test
    fun deLa1ALa2SeConservanLosBorradores() = runBlocking {
        create(
            1,
            "INSERT INTO draft VALUES ('8412345678905', 1000, 'FIRST', NULL, 'Pan', '', 'sal', 1, 0, 1, 0, 0, 0, NULL, 'UNCHECKED', 'UNCHECKED')",
            "INSERT INTO draft_photo VALUES ('8412345678905', 1, 'a.jpg', 0.0, 0.0, 1.0, 1.0, 0, 'sal', 'READ')",
            "INSERT INTO draft_item VALUES ('8412345678905', 1, 0, 'sal')",
        )
        val database = CaptureDatabase.open(context, name)
        try {
            val draft = DraftStore(database).find(Barcode.restore("8412345678905"))
            assertEquals("Pan" to "sal", draft?.let { it.name to it.items.single().text })
            assertEquals(0, ProductStore(database, PhotoStore(context.cacheDir)).approvedCount.first())
        } finally {
            database.close()
        }
    }

    @Test
    fun deLa2ALa3SeConservaLoAprobadoYNoHayCopia() = runBlocking {
        create(
            2,
            "INSERT INTO product VALUES ('8412345678905', NULL, NULL)",
            "INSERT INTO version VALUES ('8412345678905', 1, 'Pan', '', 'sal', 'FIRST', 'Ana', 1000, 't', 'UNCHECKED', 'UNCHECKED')",
            "INSERT INTO version_item VALUES ('8412345678905', 1, 1, 0, 'sal')",
            "INSERT INTO version_photo VALUES ('8412345678905', 1, 1, 'a.jpg', '00')",
        )
        val database = CaptureDatabase.open(context, name)
        try {
            val photos = PhotoStore(context.cacheDir)
            assertEquals("Pan", ProductStore(database, photos).versions(Barcode.restore("8412345678905")).single().name)
            assertEquals(null, BackupStore(database, photos).lastBackup.first())
            assertEquals(listOf(1000L), BackupStore(database, photos).approvals.first().map { it.toEpochMilli() })
        } finally {
            database.close()
        }
    }

    @Test
    fun deLa3ALa4SeConservaTodoYNoHaySinonimos() = runBlocking {
        create(
            3,
            "INSERT INTO product VALUES ('8412345678905', NULL, NULL)",
            "INSERT INTO version VALUES ('8412345678905', 1, 'Pan', '', 'sal', 'FIRST', 'Ana', 1000, 't', 'UNCHECKED', 'UNCHECKED')",
            "INSERT INTO version_item VALUES ('8412345678905', 1, 1, 0, 'sal')",
            "INSERT INTO version_photo VALUES ('8412345678905', 1, 1, 'a.jpg', '00')",
            "INSERT INTO backup_state VALUES (1, 2000)",
        )
        val database = CaptureDatabase.open(context, name)
        try {
            val photos = PhotoStore(context.cacheDir)
            assertEquals("Pan", ProductStore(database, photos).versions(Barcode.restore("8412345678905")).single().name)
            assertEquals(2000L, BackupStore(database, photos).lastBackup.first()?.toEpochMilli())
            assertEquals(emptyList(), SynonymStore(database).synonyms.first())
            assertEquals(emptyList(), SynonymStore(database).checks.first())
        } finally {
            database.close()
        }
    }

    @Test
    fun deLa4ALa5SeApuntaTodoLoAprobadoEnSuOrden() = runBlocking {
        fun version(barcode: String, number: Int, reason: String, at: Int) =
            "INSERT INTO version VALUES ('$barcode', $number, 'Pan', '', 'sal', '$reason', 'Ana', $at, 't', 'UNCHECKED', 'UNCHECKED')"
        create(
            4,
            "INSERT INTO product VALUES ('8412345678905', NULL, NULL)",
            "INSERT INTO product VALUES ('96385074', 7000, 'Ya no se vende')",
            // Con el reloj del móvil cambiado: manda el número.
            version("8412345678905", 1, "FIRST", 3000),
            version("8412345678905", 2, "ERROR_FIXED", 1000),
            version("96385074", 1, "FIRST", 2000),
            "INSERT INTO version_photo VALUES ('8412345678905', 1, 1, 'a.jpg', '00')",
            "INSERT INTO version_photo VALUES ('8412345678905', 2, 1, 'b.jpg', '00')",
            "INSERT INTO version_photo VALUES ('96385074', 1, 1, 'c.jpg', '00')",
            "INSERT INTO synonym VALUES ('raro', 'Raro', 'en:soya', 4000)",
            // El primero se dio por bueno al aprobar y va con su versión.
            "INSERT INTO allergen_check VALUES ('8412345678905', 1, 'SOY', 'raro', 'Ana', 3000)",
            "INSERT INTO allergen_check VALUES ('8412345678905', 2, 'SOY', 'raro', 'Ana', 6000)",
        )
        val database = CaptureDatabase.open(context, name)
        try {
            val bread = Barcode.restore("8412345678905")
            val soup = Barcode.restore("96385074")
            val changes = OutgoingStore(database).changes.first()
            assertEquals(
                listOf(
                    Change.SynonymSaved(Synonym("Raro", "en:soya", Instant.ofEpochMilli(4000))),
                    Change.VersionAdded(bread, 1), Change.VersionAdded(bread, 2), Change.VersionAdded(soup, 1),
                    Change.Withdrawn(soup, Withdrawal(Instant.ofEpochMilli(7000), "Ya no se vende")),
                    Change.Checked(AllergenCheck(bread, 2, Allergen.SOY, "raro", "Ana", Instant.ofEpochMilli(6000))),
                ),
                changes.map { it.change },
            )
            assertEquals(6, changes.map { it.id }.toSet().size)
            assertEquals(false, OutgoingStore(database).wifiOnly.first())
        } finally {
            database.close()
        }
    }
}
