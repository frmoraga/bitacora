package cl.francisco.bitacora.domain.model

import java.time.Instant
import java.time.LocalDate

/** One concrete time a task was done. Its meter reading, if any, lives in [MeterReading]. */
data class Entry(
    val id: Long = 0,
    val itemId: Long,
    val taskId: Long,
    val date: LocalDate,
    val description: String? = null,
    val outcome: String? = null,
    val place: String? = null,
    val costClp: Long? = null,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    companion object {
        val COST_RANGE = 0L..999_999_999L
    }
}
