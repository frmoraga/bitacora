package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The automatic reminder follows its entries (SPEC §5.5 and the §14 cases). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class AutoReminderUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var shower: Item
    private lateinit var filter: Task

    private val everySixMonths = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))

    @Before
    fun setUp() = runTest {
        app = TestApp()
        shower = app.newItem("Filtro de ducha")
        filter = app.newTask(shower, "Cambio de filtro", everySixMonths, advanceDays = 7)
    }

    @After
    fun tearDown() = app.close()

    private suspend fun record(date: String, entryId: Long? = null, description: String? = null): Long {
        val result = app.saveEntry(
            EntryDraft(entryId = entryId, itemId = shower.id, taskId = filter.id, date = d(date), description = description),
        )
        return (result as SaveEntryResult.Saved).entryId
    }

    private suspend fun dueDate() = app.autoReminder(filter)?.dueDate

    @Test
    fun `recording an entry creates the reminder six months later`() = runTest {
        val entryId = record("19-05-2026")
        val reminder = requireNotNull(app.autoReminder(filter))
        assertEquals(d("19-11-2026"), reminder.dueDate)
        assertEquals(entryId, reminder.baseEntryId)
        assertEquals(7, reminder.advanceDays)
    }

    @Test
    fun `changing the entry date moves the reminder`() = runTest {
        val entryId = record("19-05-2026")
        record("01-06-2026", entryId = entryId)
        assertEquals(d("01-12-2026"), dueDate())
    }

    @Test
    fun `deleting the last entry goes back to the previous one`() = runTest {
        record("01-03-2026")
        val last = record("01-09-2026")
        assertEquals(d("01-03-2027"), dueDate())

        app.deleteEntry(last)

        assertEquals(d("01-09-2026"), dueDate())
    }

    @Test
    fun `deleting the only entry removes the automatic reminder`() = runTest {
        val only = record("01-09-2026")
        app.deleteEntry(only)
        assertNull(app.autoReminder(filter))
    }

    @Test
    fun `changing the interval recalculates`() = runTest {
        record("01-09-2026")
        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = Recurrence(TimeInterval(3, IntervalUnit.MONTHS))))
        assertEquals(d("01-12-2026"), dueDate())

        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = Recurrence(TimeInterval(2, IntervalUnit.WEEKS))))
        assertEquals(d("15-09-2026"), dueDate())
    }

    @Test
    fun `switching reminders off removes it and switching on brings it back`() = runTest {
        record("01-09-2026")
        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = everySixMonths, remindersEnabled = false))
        assertNull(app.autoReminder(filter))

        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = everySixMonths, remindersEnabled = true))
        assertEquals(d("01-03-2027"), dueDate())
    }

    @Test
    fun `a task without entries has no reminder`() = runTest {
        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = everySixMonths, advanceDays = 14))
        assertNull(app.autoReminder(filter))
    }

    @Test
    fun `snooze survives when nothing changed and is cleared when the date changes`() = runTest {
        val entryId = record("10-05-2026") // due 10-11-2026: overdue on 19-11-2026
        val reminderId = requireNotNull(app.autoReminder(filter)).id
        assertEquals(SnoozeResult.Snoozed(d("26-11-2026")), app.snoozeReminder(reminderId, SnoozeOption.ONE_WEEK))

        record("10-05-2026", entryId = entryId, description = "Marca nueva")
        assertEquals(d("26-11-2026"), app.autoReminder(filter)?.snoozedUntil)

        record("15-05-2026", entryId = entryId, description = "Marca nueva")
        val moved = requireNotNull(app.autoReminder(filter))
        assertEquals(d("15-11-2026"), moved.dueDate)
        assertNull(moved.snoozedUntil)
    }

    @Test
    fun `only soon, due today or overdue reminders can be snoozed`() = runTest {
        record("19-10-2026") // due 19-04-2027: up to date
        val reminderId = requireNotNull(app.autoReminder(filter)).id
        assertEquals(SnoozeResult.NotAllowed, app.snoozeReminder(reminderId, SnoozeOption.ONE_DAY))
        assertEquals(SnoozeResult.InvalidDate, app.snoozeReminder(reminderId, d("19-11-2026")))
        assertNull(app.autoReminder(filter)?.snoozedUntil)
    }
}
