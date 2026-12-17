package cl.francisco.bitacora.core.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import cl.francisco.bitacora.core.database.dao.AttachmentDao
import cl.francisco.bitacora.core.database.dao.BackupDao
import cl.francisco.bitacora.core.database.dao.CategoryDao
import cl.francisco.bitacora.core.database.dao.EntryDao
import cl.francisco.bitacora.core.database.dao.ItemDao
import cl.francisco.bitacora.core.database.dao.MeterReadingDao
import cl.francisco.bitacora.core.database.dao.ReminderDao
import cl.francisco.bitacora.core.database.dao.TaskDao
import cl.francisco.bitacora.core.database.entity.AttachmentEntity
import cl.francisco.bitacora.core.database.entity.CategoryEntity
import cl.francisco.bitacora.core.database.entity.EntryEntity
import cl.francisco.bitacora.core.database.entity.ItemEntity
import cl.francisco.bitacora.core.database.entity.MeterReadingEntity
import cl.francisco.bitacora.core.database.entity.ReminderEntity
import cl.francisco.bitacora.core.database.entity.TaskEntity

/**
 * The schema (SPEC §6), exported to app/schemas/. Version 2 (phase 12) adds `tasks.repeat_overdue`.
 */
@Database(
    entities = [
        CategoryEntity::class,
        ItemEntity::class,
        TaskEntity::class,
        EntryEntity::class,
        MeterReadingEntity::class,
        ReminderEntity::class,
        AttachmentEntity::class,
    ],
    version = BitacoraDatabase.VERSION,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class BitacoraDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao

    abstract fun itemDao(): ItemDao

    abstract fun taskDao(): TaskDao

    abstract fun entryDao(): EntryDao

    abstract fun meterReadingDao(): MeterReadingDao

    abstract fun reminderDao(): ReminderDao

    abstract fun attachmentDao(): AttachmentDao

    abstract fun backupDao(): BackupDao

    companion object {
        /** Schema version; backups record it in their manifest. */
        const val VERSION = 2
        const val FILE_NAME = "bitacora.db"

        /**
         * TRUNCATE journal mode keeps the database in a single consistent file, which is what
         * Android's automatic backup copies (SPEC §11).
         */
        fun build(context: Context, seed: CategorySeed, inMemory: Boolean = false): BitacoraDatabase {
            val builder = if (inMemory) {
                // In-memory databases are only used by tests, which read rows from the test thread.
                Room.inMemoryDatabaseBuilder(context, BitacoraDatabase::class.java).allowMainThreadQueries()
            } else {
                Room.databaseBuilder(context, BitacoraDatabase::class.java, FILE_NAME)
            }
            return builder
                .setJournalMode(JournalMode.TRUNCATE)
                .addCallback(SeedCallback(seed))
                .build()
        }
    }

    private class SeedCallback(private val seed: CategorySeed) : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            seed.insertInto(db)
        }
    }
}
