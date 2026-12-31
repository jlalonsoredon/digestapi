package com.digestapi.capture.storage

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import com.digestapi.capture.domain.Barcode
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
}
