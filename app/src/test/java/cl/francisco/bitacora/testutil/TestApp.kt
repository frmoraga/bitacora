package cl.francisco.bitacora.testutil

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cl.francisco.bitacora.core.database.BitacoraDatabase
import cl.francisco.bitacora.core.database.CategorySeed
import cl.francisco.bitacora.core.files.AttachmentImporter
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.backup.BackupExporter
import cl.francisco.bitacora.core.backup.BackupImporter
import cl.francisco.bitacora.core.debug.SampleDataGenerator
import cl.francisco.bitacora.data.RoomAttachmentRepository
import cl.francisco.bitacora.data.RoomBackupRepository
import cl.francisco.bitacora.data.RoomCategoryRepository
import cl.francisco.bitacora.data.RoomEntryRepository
import cl.francisco.bitacora.data.RoomItemRepository
import cl.francisco.bitacora.data.RoomMeterReadingRepository
import cl.francisco.bitacora.data.RoomReminderRepository
import cl.francisco.bitacora.data.RoomTaskRepository
import cl.francisco.bitacora.data.RoomTransactionRunner
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.usecase.CleanUpAttachmentFiles
import cl.francisco.bitacora.domain.usecase.CompleteReminder
import cl.francisco.bitacora.domain.usecase.CreateFromTemplate
import cl.francisco.bitacora.domain.usecase.DeleteCategory
import cl.francisco.bitacora.domain.usecase.DeleteEntry
import cl.francisco.bitacora.domain.usecase.DeleteItem
import cl.francisco.bitacora.domain.usecase.DeleteMeterReading
import cl.francisco.bitacora.domain.usecase.DeleteReminder
import cl.francisco.bitacora.domain.usecase.DeleteTask
import cl.francisco.bitacora.domain.usecase.MergeTasks
import cl.francisco.bitacora.domain.usecase.MoveCategory
import cl.francisco.bitacora.domain.usecase.ObserveItemDetail
import cl.francisco.bitacora.domain.usecase.ObserveUpcoming
import cl.francisco.bitacora.domain.usecase.ReadBackupSnapshot
import cl.francisco.bitacora.domain.usecase.RestoreBackup
import cl.francisco.bitacora.domain.usecase.RecalculateAutoReminders
import cl.francisco.bitacora.domain.usecase.RunDailyCheck
import cl.francisco.bitacora.domain.usecase.SaveCategory
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveManualReminder
import cl.francisco.bitacora.domain.usecase.SaveMeterReading
import cl.francisco.bitacora.domain.usecase.SaveTask
import cl.francisco.bitacora.domain.usecase.SetItemArchived
import cl.francisco.bitacora.domain.usecase.SetTaskReminders
import cl.francisco.bitacora.domain.usecase.SnoozeReminder
import cl.francisco.bitacora.domain.usecase.TimedReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.LocalDate
import java.time.LocalTime

/**
 * The data layer and use cases wired by hand over an in-memory Room database (Robolectric).
 * Mirrors what Hilt builds in the app, with recording fakes for notifications and permissions.
 */
class TestApp(
    val time: FakeTimeProvider = FakeTimeProvider(),
    settings: AppSettings = AppSettings(),
) {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: BitacoraDatabase = BitacoraDatabase.build(context, CategorySeed(context, time), inMemory = true)

    val categories = RoomCategoryRepository(db.categoryDao(), time)
    val items = RoomItemRepository(db.itemDao(), time)
    val tasks = RoomTaskRepository(db.taskDao(), time)
    val entries = RoomEntryRepository(db.entryDao(), time)
    val readings = RoomMeterReadingRepository(db.meterReadingDao(), time)
    val reminders = RoomReminderRepository(db.reminderDao(), time)
    val attachments = RoomAttachmentRepository(db.attachmentDao(), time)
    val transaction = RoomTransactionRunner(db)
    val settings = FakeSettingsRepository(settings)
    val attachmentFiles = RecordingAttachmentFiles()

    /** Real files under Robolectric's filesDir, for the screens that pick and show attachments. */
    val storage = AttachmentStorage(context)
    val importer = AttachmentImporter(context, storage, time)

    /** Stands in for ApplicationScope: work that outlives a ViewModel. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val changes = RecordingReminderChangeListener()
    val publisher = FakeNoticePublisher()
    val permissionRequester = RecordingPermissionRequester()
    val notificationControls = FakeNotificationControls()

    val recalculate = RecalculateAutoReminders(tasks, entries, readings, reminders)
    val saveEntry = SaveEntry(
        transaction, items, tasks, entries, readings, reminders, attachments, recalculate, this.settings, attachmentFiles, changes, time,
    )
    val cleanUpAttachmentFiles = CleanUpAttachmentFiles(attachments, attachmentFiles, this.settings, time)
    val backups = RoomBackupRepository(db.backupDao())
    val readBackupSnapshot = ReadBackupSnapshot(transaction, backups)
    val restoreBackup = RestoreBackup(transaction, backups, reminders, recalculate, changes)
    val dailyCheck = FakeDailyCheckScheduler()
    val backupExporter = BackupExporter(context, readBackupSnapshot, storage, this.settings, time)
    val backupImporter = BackupImporter(context, restoreBackup, storage, dailyCheck)
    val sampleData = SampleDataGenerator(transaction, categories, items, tasks, entries, recalculate, changes, time)
    val saveCategory = SaveCategory(transaction, categories)
    val deleteCategory = DeleteCategory(transaction, categories)
    val moveCategory = MoveCategory(transaction, categories)
    val createFromTemplate = CreateFromTemplate(
        transaction, items, categories, tasks, entries, readings, reminders, recalculate, this.settings, changes, time,
    )
    val deleteEntry = DeleteEntry(transaction, entries, readings, attachments, recalculate, attachmentFiles, changes)
    val saveTask = SaveTask(transaction, items, tasks, recalculate, this.settings, changes)
    val deleteTask = DeleteTask(transaction, tasks, entries, reminders, changes)
    val mergeTasks = MergeTasks(transaction, tasks, entries, reminders, recalculate, changes)
    val saveMeterReading = SaveMeterReading(transaction, items, readings, recalculate, changes, time)
    val deleteMeterReading = DeleteMeterReading(transaction, readings, recalculate, changes)
    val saveItem = SaveItem(transaction, items, categories, tasks, readings)
    val snoozeReminder = SnoozeReminder(transaction, reminders, readings, changes, time)
    val completeReminder = CompleteReminder(transaction, reminders, changes, time)
    val observeUpcoming = ObserveUpcoming(reminders, items, categories, tasks, readings, time)
    val observeItemDetail = ObserveItemDetail(items, categories, tasks, entries, reminders, readings, time)
    val saveManualReminder = SaveManualReminder(transaction, items, tasks, reminders, changes)
    val deleteReminder = DeleteReminder(reminders, changes)
    val setTaskReminders = SetTaskReminders(transaction, tasks, recalculate, changes)
    val setItemArchived = SetItemArchived(items, reminders, changes)
    val deleteItem = DeleteItem(transaction, items, entries, attachments, reminders, attachmentFiles, changes)
    val runDailyCheck = RunDailyCheck(observeUpcoming, reminders, transaction, this.settings, publisher, time)
    val timedReminders = TimedReminders(reminders, items, categories, tasks, readings, publisher, time)

    suspend fun categoryId(name: String): Long = checkNotNull(categories.findByName(name)) { name }.id

    suspend fun newItem(name: String, category: String = "Hogar", meterUnit: String? = null): Item {
        val item = Item(categoryId = categoryId(category), name = name, meterUnit = meterUnit)
        return checkNotNull(items.get(items.insert(item)))
    }

    suspend fun newTask(item: Item, name: String, recurrence: Recurrence = Recurrence.NONE, advanceDays: Int = 7): Task {
        val task = Task(itemId = item.id, name = name, recurrence = recurrence, advanceDays = advanceDays)
        return checkNotNull(tasks.get(tasks.insert(task)))
    }

    suspend fun newManualReminder(
        item: Item,
        title: String,
        dueDate: LocalDate,
        task: Task? = null,
        dueTime: LocalTime? = null,
        advanceMinutes: Int? = null,
        advanceDays: Int = 7,
    ): Reminder {
        val reminder = Reminder(
            itemId = item.id,
            taskId = task?.id,
            source = ReminderSource.MANUAL,
            title = title,
            dueDate = dueDate,
            dueTime = dueTime,
            advanceMinutes = if (dueTime != null) advanceMinutes ?: Reminder.DEFAULT_ADVANCE_MINUTES else null,
            advanceDays = advanceDays,
        )
        return checkNotNull(reminders.get(reminders.insert(reminder)))
    }

    suspend fun autoReminder(task: Task): Reminder? = reminders.getAutoForTask(task.id).singleOrNull()

    /** Row count of a table, read straight from SQLite. */
    fun count(table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    fun close() = db.close()
}
