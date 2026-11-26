package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoReminderCalculatorTest {

    private val sixMonthsOr10k = Recurrence(time = TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000)
    private val task = Task(id = 3, itemId = 1, name = "Cambio de aceite", recurrence = sixMonthsOr10k, advanceDays = 14)
    private val entry = Entry(id = 7, itemId = 1, taskId = 3, date = d("10-07-2026"))
    private val reading = MeterReading(id = 1, itemId = 1, entryId = 7, date = d("10-07-2026"), value = 45_400)

    private fun compute(task: Task = this.task, entries: List<Entry> = listOf(entry), existing: Reminder? = null) =
        AutoReminderCalculator.compute(task, entries, listOf(reading), existing)

    private fun created(): Reminder = (compute() as AutoReminderChange.Create).reminder.copy(id = 99)

    @Test
    fun `first entry creates a pending automatic reminder`() {
        val reminder = (compute() as AutoReminderChange.Create).reminder
        assertEquals(ReminderSource.AUTO, reminder.source)
        assertEquals(ReminderState.PENDING, reminder.state)
        assertEquals(d("10-01-2027"), reminder.dueDate)
        assertEquals(55_400L, reminder.dueMeter)
        assertEquals(14, reminder.advanceDays)
        assertEquals(7L, reminder.baseEntryId)
        assertEquals(3L, reminder.taskId)
        assertNull(reminder.title)
    }

    @Test
    fun `without entries there is no reminder`() {
        assertEquals(AutoReminderChange.None, compute(entries = emptyList()))
        val existing = created()
        assertEquals(AutoReminderChange.Delete(existing), compute(entries = emptyList(), existing = existing))
    }

    @Test
    fun `nothing changed leaves the reminder untouched, snooze included`() {
        val snoozed = created().copy(snoozedUntil = d("20-01-2027"), lastNotifiedOn = d("10-01-2027"))
        assertEquals(AutoReminderChange.None, compute(existing = snoozed))
    }

    @Test
    fun `a new date updates the reminder and clears snooze and last notice`() {
        val snoozed = created().copy(snoozedUntil = d("20-01-2027"), lastNotifiedOn = d("10-01-2027"))
        val moved = entry.copy(date = d("15-07-2026"))
        val update = compute(entries = listOf(moved), existing = snoozed) as AutoReminderChange.Update
        assertEquals(99L, update.reminder.id)
        assertEquals(d("15-01-2027"), update.reminder.dueDate)
        assertNull(update.reminder.snoozedUntil)
        assertNull(update.reminder.lastNotifiedOn)
    }

    @Test
    fun `changing the advance days updates the reminder`() {
        val update = compute(task = task.copy(advanceDays = 30), existing = created()) as AutoReminderChange.Update
        assertEquals(30, update.reminder.advanceDays)
    }

    @Test
    fun `a non repeating task or a switched off one has no reminder`() {
        val existing = created()
        assertTrue(compute(task = task.copy(remindersEnabled = false), existing = existing) is AutoReminderChange.Delete)
        assertTrue(compute(task = task.copy(recurrence = Recurrence.NONE), existing = existing) is AutoReminderChange.Delete)
        assertEquals(AutoReminderChange.None, compute(task = task.copy(remindersEnabled = false)))
    }

    @Test
    fun `entries of other tasks are ignored`() {
        val other = Entry(id = 8, itemId = 1, taskId = 4, date = d("01-09-2026"))
        val reminder = (compute(entries = listOf(entry, other)) as AutoReminderChange.Create).reminder
        assertEquals(7L, reminder.baseEntryId)
    }
}
