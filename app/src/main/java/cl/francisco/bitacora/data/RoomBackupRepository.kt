package cl.francisco.bitacora.data

import cl.francisco.bitacora.core.database.dao.BackupDao
import cl.francisco.bitacora.domain.model.BackupSnapshot
import cl.francisco.bitacora.domain.repository.BackupRepository
import javax.inject.Inject

/** Reads and replaces whole tables. Rows keep their ids and timestamps; norms are derived again. */
class RoomBackupRepository @Inject constructor(private val dao: BackupDao) : BackupRepository {

    override suspend fun snapshot() = BackupSnapshot(
        categories = dao.categories().map { it.toDomain() },
        items = dao.items().map { it.toDomain() },
        tasks = dao.tasks().map { it.toDomain() },
        entries = dao.entries().map { it.toDomain() },
        readings = dao.readings().map { it.toDomain() },
        reminders = dao.reminders().map { it.toDomain() },
        attachments = dao.attachments().map { it.toDomain() },
    )

    override suspend fun replaceAll(snapshot: BackupSnapshot) {
        dao.deleteAttachments()
        dao.deleteReminders()
        dao.deleteReadings()
        dao.deleteEntries()
        dao.deleteTasks()
        dao.deleteItems()
        dao.deleteCategories()
        // Parents first, so every foreign key finds its row.
        dao.insertCategories(snapshot.categories.map { it.toEntity(it.createdAt, it.updatedAt) })
        dao.insertItems(snapshot.items.map { it.toEntity(it.createdAt, it.updatedAt) })
        dao.insertTasks(snapshot.tasks.map { it.toEntity(it.createdAt, it.updatedAt) })
        dao.insertEntries(snapshot.entries.map { it.toEntity(it.createdAt, it.updatedAt) })
        dao.insertReadings(snapshot.readings.map { it.toEntity(it.createdAt) })
        dao.insertReminders(snapshot.reminders.map { it.toEntity(it.createdAt, it.updatedAt) })
        dao.insertAttachments(snapshot.attachments.map { it.toEntity(it.createdAt) })
    }
}
