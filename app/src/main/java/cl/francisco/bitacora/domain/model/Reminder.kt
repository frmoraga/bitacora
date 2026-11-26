package cl.francisco.bitacora.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

enum class ReminderSource {
    /** Kept up to date by a repeating task. Never becomes [ReminderState.DONE]. */
    AUTO,

    /** Date (and optional time) set by the user. Never recalculated. */
    MANUAL,
}

/** Stored lifecycle of a reminder (column `status`). Not to be confused with ReminderStatus. */
enum class ReminderState { PENDING, DONE }

data class Reminder(
    val id: Long = 0,
    val itemId: Long,
    /** Required for [ReminderSource.AUTO]. */
    val taskId: Long? = null,
    val source: ReminderSource,
    /** Required for [ReminderSource.MANUAL]; AUTO reminders show the task name. */
    val title: String? = null,
    val note: String? = null,
    /** Required for MANUAL. For AUTO it is the next date by time, if the task repeats by time. */
    val dueDate: LocalDate? = null,
    /** AUTO only: meter value at which the task is due. */
    val dueMeter: Long? = null,
    /** MANUAL only. */
    val dueTime: LocalTime? = null,
    /** Only with [dueTime]: one of [ADVANCE_MINUTES_OPTIONS]. */
    val advanceMinutes: Int? = null,
    val timedNotifiedAt: Instant? = null,
    /** AUTO only: entry the dates were calculated from. */
    val baseEntryId: Long? = null,
    val advanceDays: Int,
    val state: ReminderState = ReminderState.PENDING,
    val snoozedUntil: LocalDate? = null,
    val lastNotifiedOn: LocalDate? = null,
    val completedAt: Instant? = null,
    val completedByEntryId: Long? = null,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    val isPending: Boolean get() = state == ReminderState.PENDING

    companion object {
        val ADVANCE_MINUTES_OPTIONS = listOf(0, 15, 30, 60, 120, 180)
        const val DEFAULT_ADVANCE_MINUTES = 60
    }
}
