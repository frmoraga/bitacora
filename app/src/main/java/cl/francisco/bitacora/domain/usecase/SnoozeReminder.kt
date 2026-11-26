package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import cl.francisco.bitacora.domain.schedule.EffectiveDateCalculator
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import java.time.LocalDate
import javax.inject.Inject

/** Quick snooze choices of RF-14; "a date" is passed directly to [SnoozeReminder]. */
enum class SnoozeOption {
    ONE_DAY,
    ONE_WEEK,
    ONE_MONTH,
    ;

    fun until(today: LocalDate): LocalDate = when (this) {
        ONE_DAY -> today.plusDays(1)
        ONE_WEEK -> today.plusWeeks(1)
        ONE_MONTH -> today.plusMonths(1)
    }
}

sealed interface SnoozeResult {
    data class Snoozed(val until: LocalDate) : SnoozeResult

    /** Only reminders that are Soon, Due today or Overdue can be snoozed. */
    data object NotAllowed : SnoozeResult

    /** The date must be after today. */
    data object InvalidDate : SnoozeResult

    data object NotFound : SnoozeResult
}

/** Stores `snoozedUntil`; the effective date does not change (SPEC §5.4). */
class SnoozeReminder @Inject constructor(
    private val transaction: TransactionRunner,
    private val reminders: ReminderRepository,
    private val readings: MeterReadingRepository,
    private val changes: ReminderChangeListener,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(reminderId: Long, until: LocalDate): SnoozeResult {
        val today = time.today()
        if (!until.isAfter(today)) return SnoozeResult.InvalidDate
        val result = transaction.inTransaction {
            val reminder = reminders.get(reminderId)?.takeIf { it.isPending }
                ?: return@inTransaction SnoozeResult.NotFound
            val due = EffectiveDateCalculator.calculate(reminder, readings.getByItem(reminder.itemId))
            if (!ReminderStatus.of(due.date, today, reminder.advanceDays).canSnooze) {
                return@inTransaction SnoozeResult.NotAllowed
            }
            reminders.update(reminder.copy(snoozedUntil = until))
            SnoozeResult.Snoozed(until)
        }
        // Snoozing removes the visible notice; past its date it also cancels the exact alarm.
        if (result is SnoozeResult.Snoozed) changes.onRemindersChanged(setOf(reminderId))
        return result
    }

    suspend operator fun invoke(reminderId: Long, option: SnoozeOption): SnoozeResult =
        invoke(reminderId, option.until(time.today()))
}
