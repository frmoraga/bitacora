package cl.francisco.bitacora.data

import cl.francisco.bitacora.core.database.dao.AttachmentDao
import cl.francisco.bitacora.core.database.dao.CategoryDao
import cl.francisco.bitacora.core.database.dao.EntryDao
import cl.francisco.bitacora.core.database.dao.ItemDao
import cl.francisco.bitacora.core.database.dao.MeterReadingDao
import cl.francisco.bitacora.core.database.dao.ReminderDao
import cl.francisco.bitacora.core.database.dao.TaskDao
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.HistoryEntry
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.LastActivity
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.text.TextNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

// Room-backed repositories. They stamp created_at/updated_at with TimeProvider and keep
// created_at untouched on updates, whatever the caller passes.

class RoomCategoryRepository @Inject constructor(
    private val dao: CategoryDao,
    private val time: TimeProvider,
) : CategoryRepository {
    override fun observeAll(): Flow<List<Category>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getAll(): List<Category> = dao.getAll().map { it.toDomain() }

    override suspend fun get(id: Long): Category? = dao.get(id)?.toDomain()

    override suspend fun findByName(name: String): Category? =
        dao.findByNameNorm(TextNormalizer.normalize(name))?.toDomain()

    override suspend fun insert(category: Category): Long {
        val now = time.now()
        return dao.insert(category.copy(id = 0).toEntity(createdAt = now, updatedAt = now))
    }

    override suspend fun update(category: Category) {
        val createdAt = dao.get(category.id)?.createdAt ?: return
        dao.update(category.toEntity(createdAt = createdAt, updatedAt = time.now()))
    }

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun countItems(categoryId: Long): Int = dao.countItems(categoryId)
}

class RoomItemRepository @Inject constructor(
    private val dao: ItemDao,
    private val time: TimeProvider,
) : ItemRepository {
    override fun observeAll(includeArchived: Boolean): Flow<List<Item>> =
        dao.observeAll(includeArchived).map { list -> list.map { it.toDomain() } }

    override fun observe(id: Long): Flow<Item?> = dao.observe(id).map { it?.toDomain() }

    override suspend fun getAll(): List<Item> = dao.getAll().map { it.toDomain() }

    override suspend fun get(id: Long): Item? = dao.get(id)?.toDomain()

    override suspend fun insert(item: Item): Long {
        val now = time.now()
        return dao.insert(item.copy(id = 0).toEntity(createdAt = now, updatedAt = now))
    }

    override suspend fun update(item: Item) {
        val createdAt = dao.get(item.id)?.createdAt ?: return
        dao.update(item.toEntity(createdAt = createdAt, updatedAt = time.now()))
    }

    override suspend fun delete(id: Long) = dao.delete(id)
}

class RoomTaskRepository @Inject constructor(
    private val dao: TaskDao,
    private val time: TimeProvider,
) : TaskRepository {
    override fun observeAll(): Flow<List<Task>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observe(id: Long): Flow<Task?> = dao.observe(id).map { it?.toDomain() }

    override fun observeByItem(itemId: Long): Flow<List<Task>> =
        dao.observeByItem(itemId).map { list -> list.map { it.toDomain() } }

    override suspend fun getAll(): List<Task> = dao.getAll().map { it.toDomain() }

    override suspend fun getByItem(itemId: Long): List<Task> = dao.getByItem(itemId).map { it.toDomain() }

    override suspend fun get(id: Long): Task? = dao.get(id)?.toDomain()

    override suspend fun findByName(itemId: Long, name: String): Task? =
        dao.findByNameNorm(itemId, TextNormalizer.normalize(name))?.toDomain()

    override suspend fun insert(task: Task): Long {
        val now = time.now()
        return dao.insert(task.copy(id = 0).toEntity(createdAt = now, updatedAt = now))
    }

    override suspend fun update(task: Task) {
        val createdAt = dao.get(task.id)?.createdAt ?: return
        dao.update(task.toEntity(createdAt = createdAt, updatedAt = time.now()))
    }

    override suspend fun delete(id: Long) = dao.delete(id)
}

class RoomEntryRepository @Inject constructor(
    private val dao: EntryDao,
    private val time: TimeProvider,
) : EntryRepository {
    override fun observe(id: Long): Flow<Entry?> = dao.observe(id).map { it?.toDomain() }

    override fun observeByItem(itemId: Long): Flow<List<Entry>> =
        dao.observeByItem(itemId).map { list -> list.map { it.toDomain() } }

    override fun observeLastPerItem(): Flow<List<LastActivity>> =
        dao.observeLastPerItem().map { rows ->
            rows.map { LastActivity(itemId = it.itemId, entryId = it.entryId, taskName = it.taskName, date = it.date) }
        }

    override fun observePlaces(): Flow<List<String>> = dao.observePlaces()

    override fun search(query: String): Flow<List<Entry>> =
        dao.search(escapeLike(TextNormalizer.normalize(query))).map { list -> list.map { it.toDomain() } }

    override fun observeHistory(query: String): Flow<List<HistoryEntry>> =
        dao.observeHistory(escapeLike(TextNormalizer.normalize(query))).map { rows ->
            rows.map { row ->
                HistoryEntry(
                    entry = row.entry.toDomain(),
                    itemName = row.itemName,
                    emoji = row.itemEmoji ?: row.categoryEmoji,
                    categoryId = row.categoryId,
                    taskName = row.taskName,
                    attachmentCount = row.attachmentCount,
                )
            }
        }

    override suspend fun get(id: Long): Entry? = dao.get(id)?.toDomain()

    override suspend fun getByTask(taskId: Long): List<Entry> = dao.getByTask(taskId).map { it.toDomain() }

    override suspend fun countByTask(taskId: Long): Int = dao.countByTask(taskId)

    override suspend fun countByItem(itemId: Long): Int = dao.countByItem(itemId)

    override suspend fun insert(entry: Entry): Long {
        val now = time.now()
        return dao.insert(entry.copy(id = 0).toEntity(createdAt = now, updatedAt = now))
    }

    override suspend fun update(entry: Entry) {
        val createdAt = dao.get(entry.id)?.createdAt ?: return
        dao.update(entry.toEntity(createdAt = createdAt, updatedAt = time.now()))
    }

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun moveToTask(fromTaskId: Long, toTaskId: Long) =
        dao.moveToTask(fromTaskId, toTaskId, time.now())

    private companion object {
        /** Escapes LIKE wildcards so "50%" searches for the literal text. */
        fun escapeLike(text: String): String =
            text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    }
}

class RoomMeterReadingRepository @Inject constructor(
    private val dao: MeterReadingDao,
    private val time: TimeProvider,
) : MeterReadingRepository {
    override fun observeAll(): Flow<List<MeterReading>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeByItem(itemId: Long): Flow<List<MeterReading>> =
        dao.observeByItem(itemId).map { list -> list.map { it.toDomain() } }

    override suspend fun getByItem(itemId: Long): List<MeterReading> = dao.getByItem(itemId).map { it.toDomain() }

    override suspend fun getAll(): List<MeterReading> = dao.getAll().map { it.toDomain() }

    override suspend fun get(id: Long): MeterReading? = dao.get(id)?.toDomain()

    override suspend fun getByEntry(entryId: Long): MeterReading? = dao.getByEntry(entryId)?.toDomain()

    override suspend fun insert(reading: MeterReading): Long =
        dao.insert(reading.copy(id = 0).toEntity(createdAt = time.now()))

    override suspend fun update(reading: MeterReading) {
        val createdAt = dao.get(reading.id)?.createdAt ?: return
        dao.update(reading.toEntity(createdAt = createdAt))
    }

    override suspend fun delete(id: Long) = dao.delete(id)
}

class RoomReminderRepository @Inject constructor(
    private val dao: ReminderDao,
    private val time: TimeProvider,
) : ReminderRepository {
    override fun observePending(): Flow<List<Reminder>> = dao.observePending().map { list -> list.map { it.toDomain() } }

    override fun observePendingByItem(itemId: Long): Flow<List<Reminder>> =
        dao.observePendingByItem(itemId).map { list -> list.map { it.toDomain() } }

    override suspend fun getPendingByItem(itemId: Long): List<Reminder> = dao.getPendingByItem(itemId).map { it.toDomain() }

    override suspend fun getPending(): List<Reminder> = dao.getPending().map { it.toDomain() }

    override suspend fun get(id: Long): Reminder? = dao.get(id)?.toDomain()

    override suspend fun getByTask(taskId: Long): List<Reminder> = dao.getByTask(taskId).map { it.toDomain() }

    override suspend fun getAutoForTask(taskId: Long): List<Reminder> = dao.getAutoForTask(taskId).map { it.toDomain() }

    override suspend fun getPendingManualForTask(taskId: Long): List<Reminder> =
        dao.getPendingManualForTask(taskId).map { it.toDomain() }

    override suspend fun insert(reminder: Reminder): Long {
        val now = time.now()
        return dao.insert(reminder.copy(id = 0).toEntity(createdAt = now, updatedAt = now))
    }

    override suspend fun update(reminder: Reminder) {
        val createdAt = dao.get(reminder.id)?.createdAt ?: return
        dao.update(reminder.toEntity(createdAt = createdAt, updatedAt = time.now()))
    }

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun moveManualToTask(fromTaskId: Long, toTaskId: Long) =
        dao.moveManualToTask(fromTaskId, toTaskId, time.now())
}

class RoomAttachmentRepository @Inject constructor(
    private val dao: AttachmentDao,
    private val time: TimeProvider,
) : AttachmentRepository {
    override fun observeByEntry(entryId: Long): Flow<List<Attachment>> =
        dao.observeByEntry(entryId).map { list -> list.map { it.toDomain() } }

    override suspend fun getByEntry(entryId: Long): List<Attachment> = dao.getByEntry(entryId).map { it.toDomain() }

    override suspend fun getByItem(itemId: Long): List<Attachment> = dao.getByItem(itemId).map { it.toDomain() }

    override suspend fun getAllFileNames(): List<String> = dao.getAllFileNames()

    override suspend fun insert(attachment: Attachment): Long =
        dao.insert(attachment.copy(id = 0).toEntity(createdAt = time.now()))

    override suspend fun delete(id: Long) = dao.delete(id)
}
