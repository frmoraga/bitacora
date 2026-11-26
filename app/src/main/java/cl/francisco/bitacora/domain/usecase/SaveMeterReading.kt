package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import java.time.LocalDate
import javax.inject.Inject

data class MeterReadingDraft(
    val itemId: Long,
    val date: LocalDate,
    val value: Long,
    /** Set after the user confirms a value lower than an earlier reading (RF-16). */
    val allowLower: Boolean = false,
)

enum class MeterReadingError { ITEM_NOT_FOUND, ITEM_HAS_NO_METER, NEGATIVE_VALUE, FUTURE_DATE }

sealed interface SaveMeterReadingResult {
    data class Saved(val readingId: Long) : SaveMeterReadingResult

    /** Nothing was saved: ask the user and retry with `allowLower = true`. */
    data class LowerThanPrevious(val previous: MeterReading) : SaveMeterReadingResult

    data class Invalid(val errors: Set<MeterReadingError>) : SaveMeterReadingResult
}

/** "Actualizar km" (RF-16): a reading without an entry, then every task of the item is recalculated. */
class SaveMeterReading @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val readings: MeterReadingRepository,
    private val recalculate: RecalculateAutoReminders,
    private val changes: ReminderChangeListener,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(draft: MeterReadingDraft): SaveMeterReadingResult {
        val errors = buildSet {
            if (draft.value < 0) add(MeterReadingError.NEGATIVE_VALUE)
            if (draft.date.isAfter(time.today())) add(MeterReadingError.FUTURE_DATE)
        }
        if (errors.isNotEmpty()) return SaveMeterReadingResult.Invalid(errors)

        var touched: Set<Long> = emptySet()
        val result = transaction.inTransaction {
            val item = items.get(draft.itemId) ?: return@inTransaction invalid(MeterReadingError.ITEM_NOT_FOUND)
            if (!item.hasMeter) return@inTransaction invalid(MeterReadingError.ITEM_HAS_NO_METER)
            if (!draft.allowLower) {
                higherEarlierReading(readings.getByItem(item.id), draft.date, draft.value)?.let {
                    return@inTransaction SaveMeterReadingResult.LowerThanPrevious(it)
                }
            }
            val id = readings.insert(MeterReading(itemId = item.id, date = draft.date, value = draft.value))
            touched = recalculate.forItem(item.id)
            SaveMeterReadingResult.Saved(id)
        }
        if (result is SaveMeterReadingResult.Saved) changes.onRemindersChanged(touched)
        return result
    }

    private fun invalid(error: MeterReadingError) = SaveMeterReadingResult.Invalid(setOf(error))

    companion object {
        /**
         * The highest reading dated on or before [date] when [value] is lower than it: a meter
         * does not go back, so it is probably a typo (RF-16). Null when [value] looks fine.
         */
        fun higherEarlierReading(readings: Collection<MeterReading>, date: LocalDate, value: Long): MeterReading? =
            readings
                .filter { !it.date.isAfter(date) }
                .maxByOrNull { it.value }
                ?.takeIf { value < it.value }
    }
}

/**
 * Deletes a reading taken with "Actualizar km" and recalculates every task of its item. Readings
 * recorded with an entry change or go away with their entry.
 */
class DeleteMeterReading @Inject constructor(
    private val transaction: TransactionRunner,
    private val readings: MeterReadingRepository,
    private val recalculate: RecalculateAutoReminders,
    private val changes: ReminderChangeListener,
) {
    /** False when there was nothing to delete or the reading belongs to an entry. */
    suspend operator fun invoke(readingId: Long): Boolean {
        var touched: Set<Long> = emptySet()
        val deleted = transaction.inTransaction {
            val reading = readings.get(readingId)?.takeIf { it.entryId == null } ?: return@inTransaction false
            readings.delete(reading.id)
            touched = recalculate.forItem(reading.itemId)
            true
        }
        if (deleted) changes.onRemindersChanged(touched)
        return deleted
    }
}
