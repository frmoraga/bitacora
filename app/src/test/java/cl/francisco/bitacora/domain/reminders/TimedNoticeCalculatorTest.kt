package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** SPEC §14, TimedNoticeCalculator: the dentist at 15:30 on 05-12-2026 in America/Santiago. */
class TimedNoticeCalculatorTest {

    private val santiago = ZoneId.of("America/Santiago")
    private val dentist = Reminder(
        id = 1,
        itemId = 1,
        source = ReminderSource.MANUAL,
        title = "Hora al dentista",
        dueDate = d("05-12-2026"),
        dueTime = LocalTime.of(15, 30),
        advanceMinutes = 120,
        advanceDays = 1,
    )

    private fun at(text: String) = Instant.parse(text)

    private fun decide(reminder: Reminder = dentist, now: String, archived: Boolean = false) =
        TimedNoticeCalculator.decide(reminder, archived, at(now), santiago)

    @Test
    fun `notice time with notice at the time and two hours before`() {
        // Chile is at UTC-3 in December.
        assertEquals(at("2026-12-05T18:30:00Z"), TimedNoticeCalculator.noticeAt(dentist.copy(advanceMinutes = 0), santiago))
        assertEquals(at("2026-12-05T16:30:00Z"), TimedNoticeCalculator.noticeAt(dentist, santiago))
    }

    @Test
    fun `a time skipped by the daylight saving change moves forward`() {
        // On 06-09-2026 Chile jumps from 00:00 to 01:00: 00:30 does not exist and becomes 01:30 (UTC-3).
        val midnight = dentist.copy(dueDate = d("06-09-2026"), dueTime = LocalTime.of(0, 30), advanceMinutes = 0)
        assertEquals(at("2026-09-06T04:30:00Z"), TimedNoticeCalculator.noticeAt(midnight, santiago))
    }

    @Test
    fun `before the notice time it is scheduled`() {
        assertEquals(TimedNoticeDecision.ScheduleAt(at("2026-12-05T16:30:00Z")), decide(now = "2026-12-04T12:00:00Z"))
    }

    @Test
    fun `phone back on after the notice time but before the appointment notifies at once`() {
        assertEquals(TimedNoticeDecision.NotifyNow, decide(now = "2026-12-05T17:00:00Z"))
    }

    @Test
    fun `phone back on after the appointment does not notify`() {
        assertEquals(TimedNoticeDecision.Cancel, decide(now = "2026-12-05T18:30:00Z"))
        assertEquals(TimedNoticeDecision.Cancel, decide(now = "2026-12-06T10:00:00Z"))
    }

    @Test
    fun `snoozing beyond its date cancels the alarm`() {
        assertEquals(TimedNoticeDecision.Cancel, decide(dentist.copy(snoozedUntil = d("06-12-2026")), now = "2026-12-04T12:00:00Z"))
        // Snoozed up to its own date it still rings.
        assertEquals(
            TimedNoticeDecision.ScheduleAt(at("2026-12-05T16:30:00Z")),
            decide(dentist.copy(snoozedUntil = d("05-12-2026")), now = "2026-12-04T12:00:00Z"),
        )
    }

    @Test
    fun `sent once, done, archived, without time or automatic means no alarm`() {
        val now = "2026-12-04T12:00:00Z"
        assertEquals(TimedNoticeDecision.Cancel, decide(dentist.copy(timedNotifiedAt = at("2026-12-05T16:30:00Z")), now))
        assertEquals(TimedNoticeDecision.Cancel, decide(dentist.copy(state = ReminderState.DONE), now))
        assertEquals(TimedNoticeDecision.Cancel, decide(now = now, archived = true))
        assertEquals(TimedNoticeDecision.Cancel, decide(dentist.copy(dueTime = null), now))
        assertEquals(TimedNoticeDecision.Cancel, decide(dentist.copy(source = ReminderSource.AUTO), now))
    }

    @Test
    fun `without minutes in advance it uses the default of 60`() {
        assertEquals(at("2026-12-05T17:30:00Z"), TimedNoticeCalculator.noticeAt(dentist.copy(advanceMinutes = null), santiago))
    }
}
