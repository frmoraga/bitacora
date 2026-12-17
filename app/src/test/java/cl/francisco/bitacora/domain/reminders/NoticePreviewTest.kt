package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.NoticePreview.Timing
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** The "Te avisaré…" of the task form (phase 12). Today is 19-11-2026. */
class NoticePreviewTest {

    private val today = d("19-11-2026")
    private val nine = LocalTime.of(9, 0)
    private val threeMonths = Recurrence(TimeInterval(3, IntervalUnit.MONTHS))

    private fun preview(
        recurrence: Recurrence = threeMonths,
        remindersEnabled: Boolean = true,
        advanceDays: Int = 7,
        repeatOverdue: Boolean = true,
        lastEntry: LocalDate? = null,
        settingsRepeat: Int = 7,
    ) = NoticePreview.of(recurrence, remindersEnabled, advanceDays, repeatOverdue, lastEntry, today, settingsRepeat, nine)

    private fun scheduled(preview: NoticePreview) = preview as NoticePreview.Scheduled

    @Test
    fun `without repetition or with reminders off there are no dates`() {
        assertEquals(NoticePreview.NoRepetition, preview(recurrence = Recurrence.NONE))
        assertEquals(NoticePreview.RemindersOff, preview(remindersEnabled = false))
    }

    @Test
    fun `without entries it assumes it is done today`() {
        val result = scheduled(preview())
        assertTrue(result.fromToday)
        assertEquals(d("19-02-2027"), result.due)
        assertEquals(d("12-02-2027"), result.advanceOn)
        assertEquals(Timing.AHEAD, result.timing)
        assertEquals(nine, result.notifyTime)
    }

    @Test
    fun `with entries it starts from the last one`() {
        val result = scheduled(preview(recurrence = Recurrence(TimeInterval(8, IntervalUnit.MONTHS)), lastEntry = d("10-09-2026")))
        assertTrue(!result.fromToday)
        assertEquals(d("10-05-2027"), result.due)
        assertEquals(d("03-05-2027"), result.advanceOn)
    }

    @Test
    fun `the timing follows today against the dates`() {
        // Due 10-12-2026 with 7 days of notice: the window opened on 03-12.
        assertEquals(Timing.AHEAD, scheduled(preview(lastEntry = d("10-09-2026"))).timing)
        assertEquals(Timing.IN_ADVANCE_WINDOW, scheduled(preview(lastEntry = d("10-09-2026"), advanceDays = 30)).timing)
        assertEquals(Timing.TODAY, scheduled(preview(lastEntry = d("19-08-2026"))).timing)
        assertEquals(Timing.OVERDUE, scheduled(preview(lastEntry = d("01-08-2026"))).timing)
    }

    @Test
    fun `without advance days there is no advance notice`() {
        val result = scheduled(preview(advanceDays = 0))
        assertNull(result.advanceOn)
        assertEquals(Timing.AHEAD, result.timing)
    }

    @Test
    fun `by meter only there is no date`() {
        val result = scheduled(preview(recurrence = Recurrence(meter = 10_000)))
        assertNull(result.due)
        assertEquals(10_000L, result.meterInterval)
        assertEquals(Timing.BY_METER, result.timing)
    }

    @Test
    fun `overdue notices repeat only when both Settings and the task say so`() {
        assertEquals(7, scheduled(preview()).overdueRepeatDays)
        assertEquals(0, scheduled(preview(repeatOverdue = false)).overdueRepeatDays)
        assertEquals(0, scheduled(preview(settingsRepeat = 0)).overdueRepeatDays)
    }
}
