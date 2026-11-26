package cl.francisco.bitacora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import cl.francisco.bitacora.core.database.entity.AttachmentEntity
import cl.francisco.bitacora.core.database.entity.CategoryEntity
import cl.francisco.bitacora.core.database.entity.EntryEntity
import cl.francisco.bitacora.core.database.entity.ItemEntity
import cl.francisco.bitacora.core.database.entity.MeterReadingEntity
import cl.francisco.bitacora.core.database.entity.ReminderEntity
import cl.francisco.bitacora.core.database.entity.TaskEntity

/** Whole tables for the .zip backup (SPEC §11). Inserts keep the ids of the backup. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM categories ORDER BY id")
    suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM items ORDER BY id")
    suspend fun items(): List<ItemEntity>

    @Query("SELECT * FROM tasks ORDER BY id")
    suspend fun tasks(): List<TaskEntity>

    @Query("SELECT * FROM entries ORDER BY id")
    suspend fun entries(): List<EntryEntity>

    @Query("SELECT * FROM meter_readings ORDER BY id")
    suspend fun readings(): List<MeterReadingEntity>

    @Query("SELECT * FROM reminders ORDER BY id")
    suspend fun reminders(): List<ReminderEntity>

    @Query("SELECT * FROM attachments ORDER BY id")
    suspend fun attachments(): List<AttachmentEntity>

    // Children first: categories are RESTRICT for items.
    @Query("DELETE FROM attachments")
    suspend fun deleteAttachments()

    @Query("DELETE FROM reminders")
    suspend fun deleteReminders()

    @Query("DELETE FROM meter_readings")
    suspend fun deleteReadings()

    @Query("DELETE FROM entries")
    suspend fun deleteEntries()

    @Query("DELETE FROM tasks")
    suspend fun deleteTasks()

    @Query("DELETE FROM items")
    suspend fun deleteItems()

    @Query("DELETE FROM categories")
    suspend fun deleteCategories()

    @Insert
    suspend fun insertCategories(rows: List<CategoryEntity>)

    @Insert
    suspend fun insertItems(rows: List<ItemEntity>)

    @Insert
    suspend fun insertTasks(rows: List<TaskEntity>)

    @Insert
    suspend fun insertEntries(rows: List<EntryEntity>)

    @Insert
    suspend fun insertReadings(rows: List<MeterReadingEntity>)

    @Insert
    suspend fun insertReminders(rows: List<ReminderEntity>)

    @Insert
    suspend fun insertAttachments(rows: List<AttachmentEntity>)
}
