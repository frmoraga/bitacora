package cl.francisco.bitacora.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import cl.francisco.bitacora.core.database.entity.AttachmentEntity
import cl.francisco.bitacora.core.database.entity.CategoryEntity
import cl.francisco.bitacora.core.database.entity.EntryEntity
import cl.francisco.bitacora.core.database.entity.ItemEntity
import cl.francisco.bitacora.core.database.entity.MeterReadingEntity
import cl.francisco.bitacora.core.database.entity.ReminderEntity
import cl.francisco.bitacora.core.database.entity.TaskEntity
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

// DAOs only read and write rows: no business rules here (CLAUDE.md convention 3).

/** Latest entry of an item with its task name. */
data class LastEntryRow(
    val itemId: Long,
    val entryId: Long,
    val taskName: String,
    val date: LocalDate,
)

/** An entry with what the global history shows next to it (RF-21). */
data class HistoryRow(
    @Embedded val entry: EntryEntity,
    val itemName: String,
    val itemEmoji: String?,
    val categoryId: Long,
    val categoryEmoji: String,
    val taskName: String,
    val attachmentCount: Int,
)

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sort_order, name_norm")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sort_order, name_norm")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE name_norm = :nameNorm")
    suspend fun findByNameNorm(nameNorm: String): CategoryEntity?

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM items WHERE category_id = :categoryId")
    suspend fun countItems(categoryId: Long): Int
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE (:includeArchived OR archived = 0) ORDER BY name_norm")
    fun observeAll(includeArchived: Boolean): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id")
    fun observe(id: Long): Flow<ItemEntity?>

    @Query("SELECT * FROM items ORDER BY name_norm")
    suspend fun getAll(): List<ItemEntity>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: Long): ItemEntity?

    @Insert
    suspend fun insert(item: ItemEntity): Long

    @Update
    suspend fun update(item: ItemEntity)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY name_norm")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observe(id: Long): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks WHERE item_id = :itemId ORDER BY name_norm")
    fun observeByItem(itemId: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY id")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE item_id = :itemId ORDER BY name_norm")
    suspend fun getByItem(itemId: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE item_id = :itemId AND name_norm = :nameNorm")
    suspend fun findByNameNorm(itemId: Long, nameNorm: String): TaskEntity?

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE id = :id")
    fun observe(id: Long): Flow<EntryEntity?>

    @Query("SELECT * FROM entries WHERE item_id = :itemId ORDER BY date DESC, created_at DESC, id DESC")
    fun observeByItem(itemId: Long): Flow<List<EntryEntity>>

    @Query(
        """
        SELECT e.item_id AS itemId, e.id AS entryId, t.name AS taskName, e.date AS date
        FROM entries e
        JOIN tasks t ON t.id = e.task_id
        WHERE e.id = (
            SELECT e2.id FROM entries e2
            WHERE e2.item_id = e.item_id
            ORDER BY e2.date DESC, e2.created_at DESC, e2.id DESC
            LIMIT 1
        )
        """,
    )
    fun observeLastPerItem(): Flow<List<LastEntryRow>>

    @Query(
        """
        SELECT place FROM entries
        WHERE place IS NOT NULL AND place != ''
        GROUP BY place
        ORDER BY MAX(date) DESC, MAX(id) DESC
        LIMIT 200
        """,
    )
    fun observePlaces(): Flow<List<String>>

    /** [pattern] is normalized text with LIKE wildcards escaped with a backslash. */
    @Query(
        """
        SELECT e.* FROM entries e
        JOIN items i ON i.id = e.item_id
        JOIN tasks t ON t.id = e.task_id
        WHERE i.name_norm LIKE '%' || :pattern || '%' ESCAPE '\'
           OR t.name_norm LIKE '%' || :pattern || '%' ESCAPE '\'
           OR e.search_norm LIKE '%' || :pattern || '%' ESCAPE '\'
        ORDER BY e.date DESC, e.created_at DESC, e.id DESC
        """,
    )
    fun search(pattern: String): Flow<List<EntryEntity>>

    /** Like [search], with the names the history shows; an empty [pattern] returns everything. */
    @Query(
        """
        SELECT e.*, i.name AS itemName, i.emoji AS itemEmoji, i.category_id AS categoryId,
               c.emoji AS categoryEmoji, t.name AS taskName,
               (SELECT COUNT(*) FROM attachments a WHERE a.entry_id = e.id) AS attachmentCount
        FROM entries e
        JOIN items i ON i.id = e.item_id
        JOIN tasks t ON t.id = e.task_id
        JOIN categories c ON c.id = i.category_id
        WHERE :pattern = ''
           OR i.name_norm LIKE '%' || :pattern || '%' ESCAPE '\'
           OR t.name_norm LIKE '%' || :pattern || '%' ESCAPE '\'
           OR e.search_norm LIKE '%' || :pattern || '%' ESCAPE '\'
        ORDER BY e.date DESC, e.created_at DESC, e.id DESC
        """,
    )
    fun observeHistory(pattern: String): Flow<List<HistoryRow>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun get(id: Long): EntryEntity?

    @Query("SELECT * FROM entries WHERE task_id = :taskId ORDER BY date DESC, created_at DESC, id DESC")
    suspend fun getByTask(taskId: Long): List<EntryEntity>

    @Query("SELECT COUNT(*) FROM entries WHERE task_id = :taskId")
    suspend fun countByTask(taskId: Long): Int

    @Query("SELECT COUNT(*) FROM entries WHERE item_id = :itemId")
    suspend fun countByItem(itemId: Long): Int

    @Insert
    suspend fun insert(entry: EntryEntity): Long

    @Update
    suspend fun update(entry: EntryEntity)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE entries SET task_id = :toTaskId, updated_at = :now WHERE task_id = :fromTaskId")
    suspend fun moveToTask(fromTaskId: Long, toTaskId: Long, now: Instant)
}

@Dao
interface MeterReadingDao {
    @Query("SELECT * FROM meter_readings ORDER BY item_id, date, value")
    fun observeAll(): Flow<List<MeterReadingEntity>>

    @Query("SELECT * FROM meter_readings WHERE item_id = :itemId ORDER BY date, value")
    fun observeByItem(itemId: Long): Flow<List<MeterReadingEntity>>

    @Query("SELECT * FROM meter_readings WHERE item_id = :itemId ORDER BY date, value")
    suspend fun getByItem(itemId: Long): List<MeterReadingEntity>

    @Query("SELECT * FROM meter_readings ORDER BY item_id, date, value")
    suspend fun getAll(): List<MeterReadingEntity>

    @Query("SELECT * FROM meter_readings WHERE entry_id = :entryId")
    suspend fun getByEntry(entryId: Long): MeterReadingEntity?

    @Query("SELECT * FROM meter_readings WHERE id = :id")
    suspend fun get(id: Long): MeterReadingEntity?

    @Insert
    suspend fun insert(reading: MeterReadingEntity): Long

    @Update
    suspend fun update(reading: MeterReadingEntity)

    @Query("DELETE FROM meter_readings WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ReminderDao {
    @Query(
        """
        SELECT r.* FROM reminders r
        JOIN items i ON i.id = r.item_id
        WHERE r.status = 'PENDING' AND i.archived = 0
        """,
    )
    fun observePending(): Flow<List<ReminderEntity>>

    @Query(
        """
        SELECT r.* FROM reminders r
        JOIN items i ON i.id = r.item_id
        WHERE r.status = 'PENDING' AND i.archived = 0
        """,
    )
    suspend fun getPending(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE item_id = :itemId AND status = 'PENDING'")
    fun observePendingByItem(itemId: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE item_id = :itemId AND status = 'PENDING'")
    suspend fun getPendingByItem(itemId: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE task_id = :taskId ORDER BY id")
    suspend fun getByTask(taskId: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE task_id = :taskId AND source = 'AUTO' ORDER BY id")
    suspend fun getAutoForTask(taskId: Long): List<ReminderEntity>

    @Query(
        """
        SELECT * FROM reminders
        WHERE task_id = :taskId AND source = 'MANUAL' AND status = 'PENDING'
        ORDER BY due_date, due_time, id
        """,
    )
    suspend fun getPendingManualForTask(taskId: Long): List<ReminderEntity>

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        """
        UPDATE reminders SET task_id = :toTaskId, updated_at = :now
        WHERE task_id = :fromTaskId AND source = 'MANUAL'
        """,
    )
    suspend fun moveManualToTask(fromTaskId: Long, toTaskId: Long, now: Instant)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE entry_id = :entryId ORDER BY id")
    fun observeByEntry(entryId: Long): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE entry_id = :entryId ORDER BY id")
    suspend fun getByEntry(entryId: Long): List<AttachmentEntity>

    @Query("SELECT file_name FROM attachments")
    suspend fun getAllFileNames(): List<String>

    @Query(
        """
        SELECT a.* FROM attachments a
        JOIN entries e ON e.id = a.entry_id
        WHERE e.item_id = :itemId
        ORDER BY a.id
        """,
    )
    suspend fun getByItem(itemId: Long): List<AttachmentEntity>

    @Insert
    suspend fun insert(attachment: AttachmentEntity): Long

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun delete(id: Long)
}
