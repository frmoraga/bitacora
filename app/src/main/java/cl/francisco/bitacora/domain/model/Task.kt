package cl.francisco.bitacora.domain.model

import java.time.Instant

/**
 * Something done to an item ("Cambio de aceite"). Called Task in code because Activity clashes
 * with the Android class.
 */
data class Task(
    val id: Long = 0,
    val itemId: Long,
    val name: String,
    val recurrence: Recurrence = Recurrence.NONE,
    val advanceDays: Int,
    val remindersEnabled: Boolean = true,
    /** "Si se me pasa": false stops the repeated overdue notices of its automatic reminder (SPEC §5.8). */
    val repeatOverdue: Boolean = true,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    val repeats: Boolean get() = recurrence.repeats

    /** A task keeps an automatic reminder only when it repeats and its switch is on. */
    val generatesReminder: Boolean get() = repeats && remindersEnabled

    companion object {
        val ADVANCE_DAYS_RANGE = 0..365
    }
}
