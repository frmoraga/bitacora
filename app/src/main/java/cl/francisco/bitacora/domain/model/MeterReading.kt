package cl.francisco.bitacora.domain.model

import java.time.Instant
import java.time.LocalDate

/** Meter value on a date. Linked to an entry when it was recorded with one. */
data class MeterReading(
    val id: Long = 0,
    val itemId: Long,
    val entryId: Long? = null,
    val date: LocalDate,
    val value: Long,
    val createdAt: Instant = Instant.EPOCH,
)
