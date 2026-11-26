package cl.francisco.bitacora.domain.repository

import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.BackupSnapshot
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.HistoryEntry
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.LastActivity
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.Task
import kotlinx.coroutines.flow.Flow

// Repositories keep the normalized columns (*_norm) and the created/updated timestamps.
// Writes that touch more than one table go through a use case inside a transaction.

interface CategoryRepository {
    fun observeAll(): Flow<List<Category>>

    suspend fun getAll(): List<Category>

    suspend fun get(id: Long): Category?

    suspend fun findByName(name: String): Category?

    suspend fun insert(category: Category): Long

    suspend fun update(category: Category)

    suspend fun delete(id: Long)

    suspend fun countItems(categoryId: Long): Int
}

interface ItemRepository {
    fun observeAll(includeArchived: Boolean): Flow<List<Item>>

    fun observe(id: Long): Flow<Item?>

    suspend fun getAll(): List<Item>

    suspend fun get(id: Long): Item?

    suspend fun insert(item: Item): Long

    suspend fun update(item: Item)

    suspend fun delete(id: Long)
}

interface TaskRepository {
    fun observeAll(): Flow<List<Task>>

    fun observe(id: Long): Flow<Task?>

    fun observeByItem(itemId: Long): Flow<List<Task>>

    suspend fun getAll(): List<Task>

    suspend fun getByItem(itemId: Long): List<Task>

    suspend fun get(id: Long): Task?

    /** Finds a task of the item by name, ignoring case and accents. */
    suspend fun findByName(itemId: Long, name: String): Task?

    suspend fun insert(task: Task): Long

    suspend fun update(task: Task)

    suspend fun delete(id: Long)
}

interface EntryRepository {
    fun observe(id: Long): Flow<Entry?>

    /** Newest first. */
    fun observeByItem(itemId: Long): Flow<List<Entry>>

    /** The latest entry of every item that has one. */
    fun observeLastPerItem(): Flow<List<LastActivity>>

    /** Places used before, most recently used first, for autocomplete (RF-07). */
    fun observePlaces(): Flow<List<String>>

    /** Newest first. Matches item, task, detail, outcome and place, ignoring case and accents. */
    fun search(query: String): Flow<List<Entry>>

    /** The global history: like [search] with the names to show, and everything for a blank query. */
    fun observeHistory(query: String): Flow<List<HistoryEntry>>

    suspend fun get(id: Long): Entry?

    suspend fun getByTask(taskId: Long): List<Entry>

    suspend fun countByTask(taskId: Long): Int

    suspend fun countByItem(itemId: Long): Int

    suspend fun insert(entry: Entry): Long

    suspend fun update(entry: Entry)

    suspend fun delete(id: Long)

    suspend fun moveToTask(fromTaskId: Long, toTaskId: Long)
}

interface MeterReadingRepository {
    fun observeAll(): Flow<List<MeterReading>>

    fun observeByItem(itemId: Long): Flow<List<MeterReading>>

    suspend fun getByItem(itemId: Long): List<MeterReading>

    suspend fun getAll(): List<MeterReading>

    suspend fun get(id: Long): MeterReading?

    suspend fun getByEntry(entryId: Long): MeterReading?

    suspend fun insert(reading: MeterReading): Long

    suspend fun update(reading: MeterReading)

    suspend fun delete(id: Long)
}

interface ReminderRepository {
    /** Pending reminders of items that are not archived. */
    fun observePending(): Flow<List<Reminder>>

    /** Pending reminders of one item, archived or not. */
    fun observePendingByItem(itemId: Long): Flow<List<Reminder>>

    suspend fun getPendingByItem(itemId: Long): List<Reminder>

    suspend fun getPending(): List<Reminder>

    suspend fun get(id: Long): Reminder?

    suspend fun getByTask(taskId: Long): List<Reminder>

    /** Normally zero or one; more would be a bug that the recalculation repairs. */
    suspend fun getAutoForTask(taskId: Long): List<Reminder>

    suspend fun getPendingManualForTask(taskId: Long): List<Reminder>

    suspend fun insert(reminder: Reminder): Long

    suspend fun update(reminder: Reminder)

    suspend fun delete(id: Long)

    /** Moves the manual reminders of one task to another (used when merging tasks). */
    suspend fun moveManualToTask(fromTaskId: Long, toTaskId: Long)
}

interface AttachmentRepository {
    /** In the order they were added. */
    fun observeByEntry(entryId: Long): Flow<List<Attachment>>

    suspend fun getByEntry(entryId: Long): List<Attachment>

    suspend fun getByItem(itemId: Long): List<Attachment>

    /** Internal names of every attachment, to find files without a row. */
    suspend fun getAllFileNames(): List<String>

    suspend fun insert(attachment: Attachment): Long

    suspend fun delete(id: Long)
}

/** Whole tables for the .zip backup (SPEC §11). Callers wrap both in a transaction. */
interface BackupRepository {
    suspend fun snapshot(): BackupSnapshot

    /** Deletes every row and inserts [snapshot] keeping its ids and timestamps. */
    suspend fun replaceAll(snapshot: BackupSnapshot)
}

/**
 * Attachment files on disk (SPEC §10). Files picked in a form wait in a pending folder; saving
 * moves them in before the transaction and back if it fails. Rows are deleted in the transaction,
 * files after the commit.
 */
interface AttachmentFiles {
    /** Moves processed files from the pending folder to the attachments folder. */
    suspend fun commit(fileNames: Collection<String>)

    /** Undoes [commit] when the transaction did not save them. */
    suspend fun rollback(fileNames: Collection<String>)

    /** Deletes saved files whose rows are gone. */
    suspend fun delete(fileNames: Collection<String>)

    /** Deletes pending files that will not be saved: removed from the form or discarded with it. */
    suspend fun discardPending(fileNames: Collection<String>)

    /**
     * Deletes saved files without a row ([referenced] are the names in the database) and temporary
     * files (pending, camera) more than a day old. Returns how many files went.
     */
    suspend fun cleanUp(referenced: Set<String>): Int
}
