package cl.francisco.bitacora.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.data.RoomTaskRepository
import cl.francisco.bitacora.testutil.FakeTimeProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * A database made by version 1 of the app opens in version 2: `tasks.repeat_overdue` appears, on
 * for every existing task, and Room accepts the result as the current schema.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var database: BitacoraDatabase? = null

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(BitacoraDatabase.FILE_NAME)
    }

    @Test
    fun `version 1 gains repeat_overdue, on for existing tasks`() = runBlocking {
        createVersion1()

        val migrated = BitacoraDatabase.build(context, CategorySeed(context, FakeTimeProvider())).also { database = it }
        val sqlite = migrated.openHelper.readableDatabase
        assertEquals(BitacoraDatabase.VERSION, sqlite.version)
        sqlite.query("SELECT repeat_overdue FROM tasks WHERE id = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        val task = requireNotNull(RoomTaskRepository(migrated.taskDao(), FakeTimeProvider()).get(1))
        assertEquals("Cambio de filtro", task.name)
        assertTrue(task.repeatOverdue)
    }

    /** The tables, indices and Room identity of the exported schema 1, with one task. */
    private fun createVersion1() {
        val schema = Json.parseToJsonElement(File(SCHEMA_1).readText()).jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath(BitacoraDatabase.FILE_NAME).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (entity in schema.getValue("entities").jsonArray) {
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.jsonObject.getValue("createSql").jsonPrimitive.content.replace(TABLE_NAME, table))
                entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                    db.execSQL(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace(TABLE_NAME, table))
                }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL(
                "INSERT INTO categories (id, name, name_norm, emoji, is_sensitive, sort_order, created_at, updated_at) " +
                    "VALUES (1, 'Hogar', 'hogar', '🏠', 0, 0, 0, 0)",
            )
            db.execSQL(
                "INSERT INTO items (id, category_id, name, name_norm, created_at, updated_at) " +
                    "VALUES (1, 1, 'Filtro de ducha', 'filtro de ducha', 0, 0)",
            )
            db.execSQL(
                "INSERT INTO tasks (id, item_id, name, name_norm, interval_value, interval_unit, advance_days, created_at, updated_at) " +
                    "VALUES (1, 1, 'Cambio de filtro', 'cambio de filtro', 6, 'MONTHS', 7, 0, 0)",
            )
            db.version = 1
        }
    }

    private companion object {
        /** Unit tests run from the module folder. */
        const val SCHEMA_1 = "schemas/cl.francisco.bitacora.core.database.BitacoraDatabase/1.json"
        const val TABLE_NAME = "\${TABLE_NAME}"
    }
}
