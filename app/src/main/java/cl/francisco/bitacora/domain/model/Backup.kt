package cl.francisco.bitacora.domain.model

import cl.francisco.bitacora.domain.text.TextNormalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Every row of the database, as the .zip export carries it (SPEC §11). */
data class BackupSnapshot(
    val categories: List<Category> = emptyList(),
    val items: List<Item> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val readings: List<MeterReading> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
) {
    /**
     * Why it cannot be restored as it is (a missing reference, a repeated id or name, a value out
     * of range), or null when it can. A backup is restored whole or not at all.
     */
    fun problem(): String? {
        val tables = mapOf(
            "categories" to categories.map { it.id },
            "items" to items.map { it.id },
            "tasks" to tasks.map { it.id },
            "entries" to entries.map { it.id },
            "readings" to readings.map { it.id },
            "reminders" to reminders.map { it.id },
            "attachments" to attachments.map { it.id },
        )
        tables.forEach { (table, ids) ->
            if (ids.any { it <= 0 }) return "$table: id must be positive"
            if (ids.size != ids.toSet().size) return "$table: repeated id"
        }
        val categoryIds = categories.map { it.id }.toSet()
        val itemIds = items.map { it.id }.toSet()
        val tasksById = tasks.associateBy { it.id }
        val entriesById = entries.associateBy { it.id }

        if (categories.any { it.name.isBlank() }) return "categories: blank name"
        if (categories.map { TextNormalizer.normalize(it.name) }.toSet().size != categories.size) return "categories: repeated name"
        items.forEach { item ->
            if (item.categoryId !in categoryIds) return "item ${item.id}: unknown category"
            if (item.name.isBlank()) return "item ${item.id}: blank name"
        }
        tasks.forEach { task ->
            if (task.itemId !in itemIds) return "task ${task.id}: unknown item"
            if (task.name.isBlank()) return "task ${task.id}: blank name"
            if (task.advanceDays !in Task.ADVANCE_DAYS_RANGE) return "task ${task.id}: advance days"
        }
        if (tasks.map { it.itemId to TextNormalizer.normalize(it.name) }.toSet().size != tasks.size) return "tasks: repeated name"
        entries.forEach { entry ->
            if (entry.itemId !in itemIds) return "entry ${entry.id}: unknown item"
            if (tasksById[entry.taskId]?.itemId != entry.itemId) return "entry ${entry.id}: unknown task"
        }
        readings.forEach { reading ->
            if (reading.itemId !in itemIds) return "reading ${reading.id}: unknown item"
            if (reading.entryId != null && entriesById[reading.entryId]?.itemId != reading.itemId) return "reading ${reading.id}: unknown entry"
        }
        val entryReadings = readings.mapNotNull { it.entryId }
        if (entryReadings.size != entryReadings.toSet().size) return "readings: two for one entry"
        reminders.forEach { reminder ->
            reminderProblem(reminder, itemIds, tasksById.keys, entriesById.keys)?.let { return "reminder ${reminder.id}: $it" }
        }
        attachments.forEach { attachment ->
            if (attachment.entryId !in entriesById) return "attachment ${attachment.id}: unknown entry"
            if (!isPlainFileName(attachment.fileName)) return "attachment ${attachment.id}: file name"
        }
        return null
    }

    private fun reminderProblem(reminder: Reminder, itemIds: Set<Long>, taskIds: Set<Long>, entryIds: Set<Long>): String? = when {
        reminder.itemId !in itemIds -> "unknown item"
        reminder.taskId != null && reminder.taskId !in taskIds -> "unknown task"
        reminder.source == ReminderSource.AUTO && reminder.taskId == null -> "automatic without task"
        reminder.source == ReminderSource.MANUAL && (reminder.title.isNullOrBlank() || reminder.dueDate == null) -> "manual without title or date"
        reminder.baseEntryId != null && reminder.baseEntryId !in entryIds -> "unknown base entry"
        reminder.completedByEntryId != null && reminder.completedByEntryId !in entryIds -> "unknown completing entry"
        else -> null
    }

    companion object {
        /** Attachment names are plain file names: never a path. */
        fun isPlainFileName(name: String): Boolean =
            name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name
    }
}

/** What an import shows before replacing everything (SPEC §11, "Importación"). */
data class BackupSummary(
    val exportedAt: Instant,
    val items: Int,
    val entries: Int,
    val attachments: Int,
)

/** RF-29: when Upcoming asks for a new export. */
object BackupReminder {
    const val MAX_AGE_DAYS = 30L

    /**
     * True when the last backup is more than 30 days old. Without any backup, the days count from
     * the first item: someone who just installed the app is not asked yet.
     */
    fun isDue(lastBackupAt: Instant?, firstItemAt: Instant?, today: LocalDate, zone: ZoneId): Boolean {
        val since = lastBackupAt ?: firstItemAt ?: return false
        return ChronoUnit.DAYS.between(since.atZone(zone).toLocalDate(), today) > MAX_AGE_DAYS
    }
}
