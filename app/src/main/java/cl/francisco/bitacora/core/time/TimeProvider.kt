package cl.francisco.bitacora.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * The only source of "now" in the app (CLAUDE.md convention 6). Never call `LocalDate.now()`,
 * `Instant.now()` or `System.currentTimeMillis()` anywhere else.
 */
interface TimeProvider {
    fun now(): Instant

    /** Current zone of the phone. Read on every call so time zone changes are picked up. */
    fun zone(): ZoneId

    fun today(): LocalDate = now().atZone(zone()).toLocalDate()
}

class SystemTimeProvider @Inject constructor() : TimeProvider {
    override fun now(): Instant = Instant.now()

    override fun zone(): ZoneId = ZoneId.systemDefault()
}
