package cl.francisco.bitacora.core.backup

import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.BackupSnapshot
import cl.francisco.bitacora.domain.model.BackupSummary
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * The .zip backup (SPEC §11):
 *
 * ```
 * bitacora-2026-11-19.zip
 * ├── manifest.json    format, versions, export time and counts
 * ├── data.json        every table as a list of DTOs
 * └── attachments/     the files with their internal names
 * ```
 *
 * The DTOs do not depend on the Room entities, so a schema change does not break old backups.
 * Dates, times and instants are ISO-8601 text.
 */
object BackupFormat {
    const val FORMAT = "bitacora-backup"

    /** Raise it when the format changes; imports reject backups from a newer version. */
    const val FORMAT_VERSION = 1
    const val MANIFEST = "manifest.json"
    const val DATA = "data.json"
    const val ATTACHMENTS = "attachments/"
    const val MIME_TYPE = "application/zip"

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    /** "bitacora-2026-11-19.zip". */
    fun fileName(date: LocalDate): String = "bitacora-$date.zip"

    fun manifest(snapshot: BackupSnapshot, schemaVersion: Int, appVersion: String, exportedAt: Instant) = BackupManifest(
        format = FORMAT,
        formatVersion = FORMAT_VERSION,
        schemaVersion = schemaVersion,
        appVersion = appVersion,
        exportedAt = exportedAt.toString(),
        counts = BackupCounts(
            categories = snapshot.categories.size,
            items = snapshot.items.size,
            tasks = snapshot.tasks.size,
            entries = snapshot.entries.size,
            meterReadings = snapshot.readings.size,
            reminders = snapshot.reminders.size,
            attachments = snapshot.attachments.size,
        ),
    )

    fun toData(snapshot: BackupSnapshot) = BackupData(
        categories = snapshot.categories.map { it.toDto() },
        items = snapshot.items.map { it.toDto() },
        tasks = snapshot.tasks.map { it.toDto() },
        entries = snapshot.entries.map { it.toDto() },
        meterReadings = snapshot.readings.map { it.toDto() },
        reminders = snapshot.reminders.map { it.toDto() },
        attachments = snapshot.attachments.map { it.toDto() },
    )

    /** Throws on malformed dates or unknown enum names: the backup is damaged. */
    fun toSnapshot(data: BackupData) = BackupSnapshot(
        categories = data.categories.map { it.toDomain() },
        items = data.items.map { it.toDomain() },
        tasks = data.tasks.map { it.toDomain() },
        entries = data.entries.map { it.toDomain() },
        readings = data.meterReadings.map { it.toDomain() },
        reminders = data.reminders.map { it.toDomain() },
        attachments = data.attachments.map { it.toDomain() },
    )
}

@Serializable
data class BackupManifest(
    val format: String,
    val formatVersion: Int,
    val schemaVersion: Int = 1,
    val appVersion: String = "",
    val exportedAt: String,
    val counts: BackupCounts,
) {
    fun summary() = BackupSummary(
        exportedAt = Instant.parse(exportedAt),
        items = counts.items,
        entries = counts.entries,
        attachments = counts.attachments,
    )
}

@Serializable
data class BackupCounts(
    val categories: Int = 0,
    val items: Int = 0,
    val tasks: Int = 0,
    val entries: Int = 0,
    val meterReadings: Int = 0,
    val reminders: Int = 0,
    val attachments: Int = 0,
)

@Serializable
data class BackupData(
    val categories: List<CategoryDto> = emptyList(),
    val items: List<ItemDto> = emptyList(),
    val tasks: List<TaskDto> = emptyList(),
    val entries: List<EntryDto> = emptyList(),
    val meterReadings: List<MeterReadingDto> = emptyList(),
    val reminders: List<ReminderDto> = emptyList(),
    val attachments: List<AttachmentDto> = emptyList(),
)

@Serializable
data class CategoryDto(
    val id: Long,
    val name: String,
    val emoji: String,
    val sensitive: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class ItemDto(
    val id: Long,
    val categoryId: Long,
    val name: String,
    val emoji: String? = null,
    val notes: String? = null,
    val meterUnit: String? = null,
    val archived: Boolean = false,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class TaskDto(
    val id: Long,
    val itemId: Long,
    val name: String,
    val intervalValue: Int? = null,
    val intervalUnit: String? = null,
    val meterInterval: Long? = null,
    val advanceDays: Int,
    val remindersEnabled: Boolean = true,
    /** Missing in backups made before phase 12. */
    val repeatOverdue: Boolean = true,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class EntryDto(
    val id: Long,
    val itemId: Long,
    val taskId: Long,
    val date: String,
    val description: String? = null,
    val outcome: String? = null,
    val place: String? = null,
    val costClp: Long? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class MeterReadingDto(
    val id: Long,
    val itemId: Long,
    val entryId: Long? = null,
    val date: String,
    val value: Long,
    val createdAt: String,
)

@Serializable
data class ReminderDto(
    val id: Long,
    val itemId: Long,
    val taskId: Long? = null,
    val source: String,
    val title: String? = null,
    val note: String? = null,
    val dueDate: String? = null,
    val dueMeter: Long? = null,
    val dueTime: String? = null,
    val advanceMinutes: Int? = null,
    val timedNotifiedAt: String? = null,
    val baseEntryId: Long? = null,
    val advanceDays: Int,
    val status: String,
    val snoozedUntil: String? = null,
    val lastNotifiedOn: String? = null,
    val completedAt: String? = null,
    val completedByEntryId: Long? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class AttachmentDto(
    val id: Long,
    val entryId: Long,
    val fileName: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: String,
)

private fun Category.toDto() = CategoryDto(id, name, emoji, isSensitive, sortOrder, createdAt.toString(), updatedAt.toString())

private fun CategoryDto.toDomain() = Category(id, name, emoji, sensitive, sortOrder, Instant.parse(createdAt), Instant.parse(updatedAt))

private fun Item.toDto() = ItemDto(id, categoryId, name, emoji, notes, meterUnit, archived, createdAt.toString(), updatedAt.toString())

private fun ItemDto.toDomain() =
    Item(id, categoryId, name, emoji, notes, meterUnit, archived, Instant.parse(createdAt), Instant.parse(updatedAt))

private fun Task.toDto() = TaskDto(
    id = id,
    itemId = itemId,
    name = name,
    intervalValue = recurrence.time?.value,
    intervalUnit = recurrence.time?.unit?.name,
    meterInterval = recurrence.meter,
    advanceDays = advanceDays,
    remindersEnabled = remindersEnabled,
    repeatOverdue = repeatOverdue,
    createdAt = createdAt.toString(),
    updatedAt = updatedAt.toString(),
)

private fun TaskDto.toDomain(): Task {
    // Value and unit travel together (SPEC §5.9): one without the other is no interval.
    val time = if (intervalValue != null && intervalUnit != null) TimeInterval(intervalValue, IntervalUnit.valueOf(intervalUnit)) else null
    return Task(
        id = id,
        itemId = itemId,
        name = name,
        recurrence = Recurrence(time = time, meter = meterInterval),
        advanceDays = advanceDays,
        remindersEnabled = remindersEnabled,
        repeatOverdue = repeatOverdue,
        createdAt = Instant.parse(createdAt),
        updatedAt = Instant.parse(updatedAt),
    )
}

private fun Entry.toDto() =
    EntryDto(id, itemId, taskId, date.toString(), description, outcome, place, costClp, createdAt.toString(), updatedAt.toString())

private fun EntryDto.toDomain() = Entry(
    id, itemId, taskId, LocalDate.parse(date), description, outcome, place, costClp, Instant.parse(createdAt), Instant.parse(updatedAt),
)

private fun MeterReading.toDto() = MeterReadingDto(id, itemId, entryId, date.toString(), value, createdAt.toString())

private fun MeterReadingDto.toDomain() = MeterReading(id, itemId, entryId, LocalDate.parse(date), value, Instant.parse(createdAt))

private fun Reminder.toDto() = ReminderDto(
    id = id,
    itemId = itemId,
    taskId = taskId,
    source = source.name,
    title = title,
    note = note,
    dueDate = dueDate?.toString(),
    dueMeter = dueMeter,
    dueTime = dueTime?.toString(),
    advanceMinutes = advanceMinutes,
    timedNotifiedAt = timedNotifiedAt?.toString(),
    baseEntryId = baseEntryId,
    advanceDays = advanceDays,
    status = state.name,
    snoozedUntil = snoozedUntil?.toString(),
    lastNotifiedOn = lastNotifiedOn?.toString(),
    completedAt = completedAt?.toString(),
    completedByEntryId = completedByEntryId,
    createdAt = createdAt.toString(),
    updatedAt = updatedAt.toString(),
)

private fun ReminderDto.toDomain() = Reminder(
    id = id,
    itemId = itemId,
    taskId = taskId,
    source = ReminderSource.valueOf(source),
    title = title,
    note = note,
    dueDate = dueDate?.let(LocalDate::parse),
    dueMeter = dueMeter,
    dueTime = dueTime?.let(LocalTime::parse),
    advanceMinutes = advanceMinutes,
    timedNotifiedAt = timedNotifiedAt?.let(Instant::parse),
    baseEntryId = baseEntryId,
    advanceDays = advanceDays,
    state = ReminderState.valueOf(status),
    snoozedUntil = snoozedUntil?.let(LocalDate::parse),
    lastNotifiedOn = lastNotifiedOn?.let(LocalDate::parse),
    completedAt = completedAt?.let(Instant::parse),
    completedByEntryId = completedByEntryId,
    createdAt = Instant.parse(createdAt),
    updatedAt = Instant.parse(updatedAt),
)

private fun Attachment.toDto() = AttachmentDto(id, entryId, fileName, displayName, mimeType, sizeBytes, createdAt.toString())

private fun AttachmentDto.toDomain() = Attachment(id, entryId, fileName, displayName, mimeType, sizeBytes, Instant.parse(createdAt))
