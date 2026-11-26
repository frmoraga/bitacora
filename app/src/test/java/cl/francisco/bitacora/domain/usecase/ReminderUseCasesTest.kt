package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalTime

/** Manual reminders (RF-12, SPEC §5.6, §5.11) and the reminder part of the entry form (RF-09). */
@RunWith(AndroidJUnit4::class)
class ReminderUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var dentist: Item

    private val sixMonths = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))

    @Before
    fun setUp() = runTest {
        app = TestApp()
        dentist = app.newItem("Dentista", "Salud")
    }

    @After
    fun tearDown() = app.close()

    private fun draft(
        title: String = "Hora al dentista",
        date: String? = "05-12-2026",
        time: LocalTime? = null,
        advanceDays: Int = 1,
        advanceMinutes: Int? = null,
        reminderId: Long? = null,
        note: String? = null,
    ) = ManualReminderDraft(
        reminderId = reminderId,
        itemId = dentist.id,
        title = title,
        dueDate = date?.let(::d),
        dueTime = time,
        advanceDays = advanceDays,
        advanceMinutes = advanceMinutes,
        note = note,
    )

    @Test
    fun `a timed manual reminder notifies 60 minutes before by default`() = runTest {
        val saved = app.saveManualReminder(draft(title = "  Hora al dentista ", time = LocalTime.of(15, 30), note = " ")) as SaveReminderResult.Saved
        assertTrue(saved.created)
        val reminder = requireNotNull(app.reminders.get(saved.reminderId))
        assertEquals(ReminderSource.MANUAL, reminder.source)
        assertEquals(ReminderState.PENDING, reminder.state)
        assertEquals("Hora al dentista", reminder.title)
        assertEquals(d("05-12-2026"), reminder.dueDate)
        assertEquals(LocalTime.of(15, 30), reminder.dueTime)
        assertEquals(60, reminder.advanceMinutes)
        assertNull(reminder.note)
    }

    @Test
    fun `without a time there are no minutes in advance`() = runTest {
        val saved = app.saveManualReminder(draft(advanceMinutes = 120)) as SaveReminderResult.Saved
        assertNull(app.reminders.get(saved.reminderId)?.advanceMinutes)
    }

    @Test
    fun `manual reminders need a title, a date and valid notice times`() = runTest {
        assertEquals(
            SaveReminderResult.Invalid(
                setOf(
                    ReminderError.TITLE_REQUIRED,
                    ReminderError.DATE_REQUIRED,
                    ReminderError.INVALID_ADVANCE_DAYS,
                    ReminderError.INVALID_ADVANCE_MINUTES,
                ),
            ),
            app.saveManualReminder(draft(title = " ", date = null, time = LocalTime.NOON, advanceDays = 400, advanceMinutes = 45)),
        )
        val car = app.newItem("Auto", "Vehículos")
        val oil = app.newTask(car, "Cambio de aceite")
        assertEquals(
            SaveReminderResult.Invalid(setOf(ReminderError.TASK_NOT_FOUND)),
            app.saveManualReminder(draft().copy(taskId = oil.id)),
        )
        assertEquals(0, app.count("reminders"))
    }

    @Test
    fun `moving the date clears snooze and notices, editing the note keeps them`() = runTest {
        val id = (app.saveManualReminder(draft(time = LocalTime.of(15, 30))) as SaveReminderResult.Saved).reminderId
        val notified = requireNotNull(app.reminders.get(id)).copy(
            snoozedUntil = d("06-12-2026"),
            lastNotifiedOn = d("04-12-2026"),
            timedNotifiedAt = Instant.parse("2026-12-05T16:30:00Z"),
        )
        app.reminders.update(notified)

        app.saveManualReminder(draft(time = LocalTime.of(15, 30), reminderId = id, note = "Llevar radiografía"))
        val sameDate = requireNotNull(app.reminders.get(id))
        assertEquals("Llevar radiografía", sameDate.note)
        assertEquals(d("06-12-2026"), sameDate.snoozedUntil)
        assertNotNull(sameDate.timedNotifiedAt)

        app.saveManualReminder(draft(date = "12-12-2026", time = LocalTime.of(15, 30), reminderId = id))
        val moved = requireNotNull(app.reminders.get(id))
        assertEquals(d("12-12-2026"), moved.dueDate)
        assertNull(moved.snoozedUntil)
        assertNull(moved.lastNotifiedOn)
        assertNull(moved.timedNotifiedAt)
    }

    @Test
    fun `changing only the minutes in advance clears the timed notice`() = runTest {
        val id = (app.saveManualReminder(draft(time = LocalTime.of(15, 30))) as SaveReminderResult.Saved).reminderId
        app.reminders.update(requireNotNull(app.reminders.get(id)).copy(timedNotifiedAt = Instant.EPOCH, lastNotifiedOn = d("04-12-2026")))

        app.saveManualReminder(draft(time = LocalTime.of(15, 30), advanceMinutes = 120, reminderId = id))

        val edited = requireNotNull(app.reminders.get(id))
        assertNull(edited.timedNotifiedAt)
        assertEquals(d("04-12-2026"), edited.lastNotifiedOn)
    }

    @Test
    fun `only manual reminders can be deleted`() = runTest {
        val control = app.newTask(dentist, "Control", sixMonths)
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = control.id, date = d("01-09-2026")))
        val auto = requireNotNull(app.autoReminder(control))
        val manual = app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))

        assertFalse(app.deleteReminder(auto.id))
        assertTrue(app.deleteReminder(manual.id))
        assertNull(app.reminders.get(manual.id))
        assertFalse(app.deleteReminder(manual.id))
    }

    @Test
    fun `stop reminding switches the task off and removes its automatic reminder`() = runTest {
        val control = app.newTask(dentist, "Control", sixMonths)
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = control.id, date = d("01-09-2026")))

        assertTrue(app.setTaskReminders(control.id, enabled = false))
        assertFalse(requireNotNull(app.tasks.get(control.id)).remindersEnabled)
        assertNull(app.autoReminder(control))

        app.setTaskReminders(control.id, enabled = true)
        assertEquals(d("01-03-2027"), app.autoReminder(control)?.dueDate)
    }

    @Test
    fun `repeat every from the entry form sets the task repetition`() = runTest {
        val result = app.saveEntry(
            EntryDraft(itemId = dentist.id, taskName = "Control", date = d("19-11-2026"), newRecurrence = sixMonths),
        ) as SaveEntryResult.Saved
        val task = requireNotNull(app.tasks.get(result.taskId))
        assertEquals(sixMonths, task.recurrence)
        assertEquals(d("19-05-2027"), app.autoReminder(task)?.dueDate)
    }

    @Test
    fun `an invalid repetition saves nothing`() = runTest {
        val result = app.saveEntry(
            EntryDraft(
                itemId = dentist.id,
                taskName = "Control",
                date = d("19-11-2026"),
                newRecurrence = Recurrence(TimeInterval(0, IntervalUnit.MONTHS)),
            ),
        )
        assertEquals(SaveEntryResult.Invalid(setOf(EntryError.INVALID_RECURRENCE)), result)
        assertEquals(0, app.count("entries"))
        assertEquals(0, app.count("tasks"))
    }

    @Test
    fun `remind once creates a manual reminder named after the task`() = runTest {
        val consult = app.saveEntry(
            EntryDraft(
                itemId = dentist.id,
                taskName = "Consulta",
                date = d("19-11-2026"),
                oneTimeReminder = OneTimeReminderDraft(date = d("19-02-2027")),
            ),
        ) as SaveEntryResult.Saved
        val withTime = app.saveEntry(
            EntryDraft(
                itemId = dentist.id,
                taskId = consult.taskId,
                date = d("19-11-2026"),
                oneTimeReminder = OneTimeReminderDraft(date = d("05-12-2026"), time = LocalTime.of(15, 30)),
            ),
        ) as SaveEntryResult.Saved

        val manual = app.reminders.getPendingManualForTask(consult.taskId).sortedBy { it.dueDate }
        assertEquals(2, manual.size)
        val timed = manual.first()
        assertEquals("Consulta", timed.title)
        assertEquals(1, timed.advanceDays)
        assertEquals(60, timed.advanceMinutes)
        val untimed = manual.last()
        assertEquals(d("19-02-2027"), untimed.dueDate)
        assertEquals(7, untimed.advanceDays)
        assertNull(untimed.advanceMinutes)
        // The reminder made by an entry is never completed by that same entry.
        assertEquals(ReminderState.PENDING, app.reminders.get(timed.id)?.state)
        assertEquals(consult.taskId, withTime.taskId)
    }

    @Test
    fun `the item detail shows each task's automatic reminder and the manual ones`() = runTest {
        val control = app.newTask(dentist, "Control", sixMonths, advanceDays = 14)
        app.newTask(dentist, "Limpieza", sixMonths)
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = control.id, date = d("10-05-2026")))
        app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))

        val detail = requireNotNull(app.observeItemDetail(dentist.id).first())

        val controlSummary = detail.repeatingTasks.first()
        assertEquals("Control", controlSummary.task.name)
        assertEquals(d("10-11-2026"), controlSummary.autoReminder?.due?.date)
        assertEquals(ReminderStatus.OVERDUE, controlSummary.autoReminder?.status)
        // RF-15: repeating without entries has no reminder and goes last.
        assertEquals("Limpieza", detail.repeatingTasks.last().task.name)
        assertNull(detail.repeatingTasks.last().autoReminder)
        assertEquals(listOf("Hora al dentista"), detail.manualReminders.map { it.title })
    }
}
