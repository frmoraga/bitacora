package cl.francisco.bitacora.feature.entries

import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.schedule.DueDateCalculator
import cl.francisco.bitacora.domain.text.TextNormalizer
import java.time.Instant
import java.time.LocalDate

/** Autocomplete and "Igual que la última vez" for the entry form (RF-07, RF-08). */
object EntrySuggestions {
    const val MAX_TASKS = 6
    const val MAX_PLACES = 5

    /** Values copied by the "Igual que la última vez" chip. */
    data class LastValues(val place: String?, val costClp: Long?)

    /**
     * Task names of the item that contain what was typed (ignoring case and accents), most
     * recently used first. The exact match is left out: it is already in the field.
     */
    fun tasks(typed: String, tasks: List<Task>, itemEntries: List<Entry>): List<String> {
        val needle = TextNormalizer.normalize(typed)
        val lastUse = itemEntries.groupBy { it.taskId }.mapValues { (_, entries) -> entries.maxOf { it.date } }
        return tasks
            .filter { task ->
                val name = TextNormalizer.normalize(task.name)
                name != needle && (needle.isEmpty() || name.contains(needle))
            }
            .sortedWith(
                compareByDescending<Task> { lastUse[it.id] }.thenBy { TextNormalizer.normalize(it.name) },
            )
            .take(MAX_TASKS)
            .map { it.name }
    }

    /** Places used before that contain what was typed, most recent first. */
    fun places(typed: String, places: List<String>): List<String> {
        val needle = TextNormalizer.normalize(typed)
        return places
            .filter { place ->
                val normalized = TextNormalizer.normalize(place)
                normalized != needle && (needle.isEmpty() || normalized.contains(needle))
            }
            .take(MAX_PLACES)
    }

    /** The task of the item whose name matches [typed], ignoring case and accents. */
    fun matchingTask(typed: String, tasks: List<Task>): Task? {
        val needle = TextNormalizer.normalize(typed)
        if (needle.isEmpty()) return null
        return tasks.firstOrNull { TextNormalizer.normalize(it.name) == needle }
    }

    /**
     * When the task's automatic reminder will be once this entry is saved: counted from whichever
     * entry ends up last, this one (dated [formDate], with the meter [formMeter] typed in the
     * form) or a later one (SPEC §5.1, §5.2).
     */
    fun repeatingPreview(
        task: Task,
        formDate: LocalDate,
        formMeter: Long?,
        itemEntries: List<Entry>,
        editingEntryId: Long?,
        itemReadings: List<MeterReading>,
    ): RepeatingPreview {
        // The entry being saved is the newest one created on its date.
        val saving = Entry(id = editingEntryId ?: 0, itemId = task.itemId, taskId = task.id, date = formDate, createdAt = Instant.MAX)
        val others = itemEntries.filter { it.taskId == task.id && it.id != editingEntryId }
        val last = DueDateCalculator.lastEntry(others + saving) ?: saving
        // The meter typed in the form replaces the reading the entry had.
        val readings = itemReadings.filter { editingEntryId == null || it.entryId != editingEntryId } +
            listOfNotNull(formMeter?.let { MeterReading(itemId = task.itemId, entryId = saving.id, date = formDate, value = it) })
        return RepeatingPreview(
            taskId = task.id,
            recurrence = task.recurrence,
            remindersEnabled = task.remindersEnabled,
            dueDate = DueDateCalculator.dueDate(last, task.recurrence.time),
            dueMeter = DueDateCalculator.dueMeter(last, task.recurrence.meter, readings),
        )
    }

    /**
     * Place and cost of the task's last entry (other than the one being edited), when it has
     * at least one of them.
     */
    fun lastValues(task: Task?, itemEntries: List<Entry>, editingEntryId: Long?): LastValues? {
        task ?: return null
        val last = DueDateCalculator.lastEntry(itemEntries.filter { it.taskId == task.id && it.id != editingEntryId })
            ?: return null
        if (last.place == null && last.costClp == null) return null
        return LastValues(place = last.place, costClp = last.costClp)
    }
}
