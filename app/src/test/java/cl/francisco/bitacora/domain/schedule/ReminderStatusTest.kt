package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderStatusTest {

    private val due = d("10-12-2026")

    private fun status(today: String, advanceDays: Int = 7) = ReminderStatus.of(due, d(today), advanceDays)

    @Test
    fun `overdue starts the day after the due date`() {
        assertEquals(ReminderStatus.OVERDUE, status("11-12-2026"))
        assertEquals(ReminderStatus.OVERDUE, status("10-01-2027"))
    }

    @Test
    fun `due today`() {
        assertEquals(ReminderStatus.DUE_TODAY, status("10-12-2026"))
    }

    @Test
    fun `soon within 7 days by default`() {
        assertEquals(ReminderStatus.SOON, status("09-12-2026"))
        assertEquals(ReminderStatus.SOON, status("03-12-2026"))
        assertEquals(ReminderStatus.UP_TO_DATE, status("02-12-2026"))
    }

    @Test
    fun `soon uses the advance days when longer than 7`() {
        assertEquals(ReminderStatus.SOON, status("26-11-2026", advanceDays = 14))
        assertEquals(ReminderStatus.UP_TO_DATE, status("25-11-2026", advanceDays = 14))
    }

    @Test
    fun `soon never shrinks below 7 days`() {
        assertEquals(ReminderStatus.SOON, status("03-12-2026", advanceDays = 0))
        assertEquals(ReminderStatus.SOON, status("03-12-2026", advanceDays = 3))
    }

    @Test
    fun `unknown date has no estimate`() {
        assertEquals(ReminderStatus.NO_ESTIMATE, ReminderStatus.of(null, d("10-12-2026"), 7))
    }

    @Test
    fun `only soon, today and overdue can be snoozed`() {
        assertTrue(ReminderStatus.SOON.canSnooze)
        assertTrue(ReminderStatus.DUE_TODAY.canSnooze)
        assertTrue(ReminderStatus.OVERDUE.canSnooze)
        assertFalse(ReminderStatus.UP_TO_DATE.canSnooze)
        assertFalse(ReminderStatus.NO_ESTIMATE.canSnooze)
    }
}
