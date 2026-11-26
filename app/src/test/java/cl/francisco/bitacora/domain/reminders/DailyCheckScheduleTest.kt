package cl.francisco.bitacora.domain.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class DailyCheckScheduleTest {

    private val nine = LocalTime.of(9, 0)
    private val santiago = ZoneId.of("America/Santiago")

    @Test
    fun `notices go out between the notice time and 22 00`() {
        assertFalse(DailyCheckSchedule.isOpen(LocalTime.of(8, 59), nine))
        assertTrue(DailyCheckSchedule.isOpen(nine, nine))
        assertTrue(DailyCheckSchedule.isOpen(LocalTime.of(22, 0), nine))
        assertFalse(DailyCheckSchedule.isOpen(LocalTime.of(22, 1), nine))
    }

    @Test
    fun `next run is today if the time has not come, otherwise tomorrow`() {
        val morning = ZonedDateTime.of(2026, 11, 19, 8, 0, 0, 0, santiago)
        assertEquals(ZonedDateTime.of(2026, 11, 19, 9, 0, 0, 0, santiago), DailyCheckSchedule.nextRun(morning, nine))
        val atNine = morning.withHour(9)
        assertEquals(ZonedDateTime.of(2026, 11, 20, 9, 0, 0, 0, santiago), DailyCheckSchedule.nextRun(atNine, nine))
        assertEquals(Duration.ofHours(23), DailyCheckSchedule.delayUntilNext(morning.withHour(10), nine))
    }

    @Test
    fun `the delay follows the daylight saving change`() {
        // Clocks jump forward on the night of 05-09-2026: the next 09:00 is 22 real hours away.
        val beforeChange = ZonedDateTime.of(2026, 9, 5, 10, 0, 0, 0, santiago)
        assertEquals(Duration.ofHours(22), DailyCheckSchedule.delayUntilNext(beforeChange, nine))
    }
}
