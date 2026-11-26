package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EntryAndTaskUseCasesTest {

    private lateinit var app: TestApp

    private val oilRecurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000)

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun `a new task name creates a task that does not repeat`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        val result = app.saveEntry(EntryDraft(itemId = car.id, taskName = "  Choque ", date = d("01-11-2026"))) as SaveEntryResult.Saved

        assertTrue(result.createdTask)
        val task = requireNotNull(app.tasks.get(result.taskId))
        assertEquals("Choque", task.name)
        assertFalse(task.repeats)
        assertEquals(7, task.advanceDays)
        assertNull(app.autoReminder(task))
    }

    @Test
    fun `an existing name is reused ignoring case and accents`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        val revision = app.newTask(car, "Revisión técnica")
        val result = app.saveEntry(EntryDraft(itemId = car.id, taskName = "REVISION TECNICA", date = d("01-11-2026"))) as SaveEntryResult.Saved
        assertFalse(result.createdTask)
        assertEquals(revision.id, result.taskId)
    }

    @Test
    fun `invalid entries are rejected before touching the database`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val result = app.saveEntry(
            EntryDraft(itemId = shower.id, taskName = " ", date = d("20-11-2026"), costClp = 1_000_000_000, meterValue = -1),
        )
        assertEquals(
            SaveEntryResult.Invalid(
                setOf(EntryError.TASK_REQUIRED, EntryError.FUTURE_DATE, EntryError.COST_OUT_OF_RANGE, EntryError.NEGATIVE_METER),
            ),
            result,
        )
        assertEquals(0, app.count("tasks"))
        assertEquals(0, app.count("entries"))
    }

    @Test
    fun `a meter value needs an item with a meter`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        assertEquals(
            SaveEntryResult.Invalid(setOf(EntryError.ITEM_HAS_NO_METER)),
            app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Cambio", date = d("01-11-2026"), meterValue = 10)),
        )
    }

    @Test
    fun `oil change with km gives a date and a meter due`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        val oil = app.newTask(car, "Cambio de aceite", oilRecurrence, advanceDays = 14)
        app.saveEntry(
            EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), place = "Taller", costClp = 42_990, meterValue = 45_400),
        )
        val reminder = requireNotNull(app.autoReminder(oil))
        assertEquals(d("10-01-2027"), reminder.dueDate)
        assertEquals(55_400L, reminder.dueMeter)
        assertEquals(45_400L, app.readings.getByItem(car.id).single().value)
    }

    @Test
    fun `editing the entry keeps its reading in step`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        val oil = app.newTask(car, "Cambio de aceite", oilRecurrence)
        val saved = app.saveEntry(EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), meterValue = 45_400)) as SaveEntryResult.Saved

        app.saveEntry(EntryDraft(entryId = saved.entryId, itemId = car.id, taskId = oil.id, date = d("12-07-2026"), meterValue = 45_500))
        val reading = requireNotNull(app.readings.getByEntry(saved.entryId))
        assertEquals(45_500L, reading.value)
        assertEquals(d("12-07-2026"), reading.date)
        assertEquals(55_500L, app.autoReminder(oil)?.dueMeter)

        app.saveEntry(EntryDraft(entryId = saved.entryId, itemId = car.id, taskId = oil.id, date = d("12-07-2026")))
        assertNull(app.readings.getByEntry(saved.entryId))
        assertNull(app.autoReminder(oil)?.dueMeter)
    }

    @Test
    fun `a new reading recalculates every task of the item`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        val tires = app.newTask(car, "Rotación de neumáticos", Recurrence(meter = 10_000))
        app.saveEntry(EntryDraft(itemId = car.id, taskId = tires.id, date = d("01-07-2026")))
        assertNull(app.autoReminder(tires)?.dueMeter)

        val result = app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("30-06-2026"), value = 44_000))

        assertTrue(result is SaveMeterReadingResult.Saved)
        assertEquals(54_000L, app.autoReminder(tires)?.dueMeter)
    }

    @Test
    fun `a lower reading asks for confirmation`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-07-2026"), value = 45_400))

        val lower = app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("01-11-2026"), value = 4_540))
        assertEquals(45_400L, (lower as SaveMeterReadingResult.LowerThanPrevious).previous.value)
        assertEquals(1, app.readings.getByItem(car.id).size)

        val forced = app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("01-11-2026"), value = 4_540, allowLower = true))
        assertTrue(forced is SaveMeterReadingResult.Saved)
        assertEquals(2, app.readings.getByItem(car.id).size)
    }

    @Test
    fun `readings need a meter, a value of at least 0 and a date up to today`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        assertEquals(
            SaveMeterReadingResult.Invalid(setOf(MeterReadingError.ITEM_HAS_NO_METER)),
            app.saveMeterReading(MeterReadingDraft(itemId = shower.id, date = d("01-11-2026"), value = 10)),
        )
        assertEquals(
            SaveMeterReadingResult.Invalid(setOf(MeterReadingError.NEGATIVE_VALUE, MeterReadingError.FUTURE_DATE)),
            app.saveMeterReading(MeterReadingDraft(itemId = shower.id, date = d("20-11-2026"), value = -1)),
        )
    }

    @Test
    fun `saving an entry completes the chosen manual reminders of its task`() = runTest {
        val doctor = app.newItem("Médico general", "Salud")
        val visit = app.newTask(doctor, "Consulta")
        val control = app.newManualReminder(doctor, "Control en 3 meses", d("10-11-2026"), task = visit)
        val untouched = app.newManualReminder(doctor, "Otro control", d("10-12-2026"), task = visit)

        val saved = app.saveEntry(
            EntryDraft(itemId = doctor.id, taskId = visit.id, date = d("19-11-2026"), completeReminderIds = setOf(control.id)),
        ) as SaveEntryResult.Saved

        val done = requireNotNull(app.reminders.get(control.id))
        assertEquals(ReminderState.DONE, done.state)
        assertEquals(saved.entryId, done.completedByEntryId)
        assertTrue(done.completedAt != null)
        assertEquals(ReminderState.PENDING, app.reminders.get(untouched.id)?.state)
    }

    @Test
    fun `automatic reminders cannot be marked as done`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        val control = app.newTask(dentist, "Control", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = control.id, date = d("01-11-2026")))
        val auto = requireNotNull(app.autoReminder(control))
        assertEquals(CompleteReminderResult.NotAllowed, app.completeReminder(auto.id))

        val manual = app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))
        assertEquals(CompleteReminderResult.Completed, app.completeReminder(manual.id))
        assertEquals(CompleteReminderResult.NotAllowed, app.completeReminder(manual.id))
    }

    @Test
    fun `deleting an entry deletes its attachment files after the rows`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        val saved = app.saveEntry(EntryDraft(itemId = car.id, taskName = "Choque", date = d("01-11-2026"))) as SaveEntryResult.Saved
        listOf("a.jpg", "b.pdf").forEach {
            app.attachments.insert(
                Attachment(entryId = saved.entryId, fileName = it, displayName = it, mimeType = Attachment.MIME_PDF, sizeBytes = 1),
            )
        }

        assertTrue(app.deleteEntry(saved.entryId))

        assertEquals(0, app.count("attachments"))
        assertEquals(listOf("a.jpg", "b.pdf"), app.attachmentFiles.deleted)
        assertFalse(app.deleteEntry(saved.entryId))
    }

    @Test
    fun `tasks with entries are not deleted`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        val crash = app.newTask(car, "Choque")
        val empty = app.newTask(car, "Lavado")
        app.saveEntry(EntryDraft(itemId = car.id, taskId = crash.id, date = d("01-11-2026")))

        assertEquals(DeleteTaskResult.HasEntries(1), app.deleteTask(crash.id))
        assertEquals(DeleteTaskResult.Deleted, app.deleteTask(empty.id))
        assertEquals(DeleteTaskResult.NotFound, app.deleteTask(empty.id))
    }

    @Test
    fun `task validation follows the spec rules`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val result = app.saveTask(
            TaskDraft(
                itemId = shower.id,
                name = "",
                recurrence = Recurrence(TimeInterval(1_000, IntervalUnit.DAYS), meter = 0),
                advanceDays = 400,
            ),
        )
        assertEquals(
            SaveTaskResult.Invalid(
                setOf(TaskError.NAME_REQUIRED, TaskError.INVALID_TIME_INTERVAL, TaskError.INVALID_METER_INTERVAL, TaskError.INVALID_ADVANCE_DAYS),
            ),
            result,
        )
        assertEquals(
            SaveTaskResult.Invalid(setOf(TaskError.ITEM_HAS_NO_METER)),
            app.saveTask(TaskDraft(itemId = shower.id, name = "Cambio", recurrence = Recurrence(meter = 1_000))),
        )
    }

    @Test
    fun `new tasks take the default advance days from settings`() = runTest {
        app.settings.update { it.copy(defaultAdvanceDays = 30) }
        val shower = app.newItem("Filtro de ducha")
        val saved = app.saveTask(TaskDraft(itemId = shower.id, name = "Cambio de filtro")) as SaveTaskResult.Saved
        assertEquals(30, app.tasks.get(saved.taskId)?.advanceDays)
    }

    @Test
    fun `merging moves entries and manual reminders and keeps a single automatic reminder`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        val sixMonths = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))
        val control = app.newTask(dentist, "Control", sixMonths)
        val duplicate = app.newTask(dentist, "Control dental", sixMonths)
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = control.id, date = d("01-03-2026")))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = duplicate.id, date = d("01-09-2026")))
        val manual = app.newManualReminder(dentist, "Pedir hora", d("01-12-2026"), task = duplicate)

        assertEquals(MergeTasksResult.Merged, app.mergeTasks(duplicate.id, control.id))

        assertNull(app.tasks.get(duplicate.id))
        assertEquals(2, app.entries.countByTask(control.id))
        assertEquals(control.id, app.reminders.get(manual.id)?.taskId)
        val autos = app.reminders.getAutoForTask(control.id)
        assertEquals(1, autos.size)
        assertEquals(d("01-03-2027"), autos.single().dueDate)
        assertEquals(1, app.reminders.getByTask(control.id).count { it.source == ReminderSource.MANUAL })
        assertEquals(MergeTasksResult.Invalid, app.mergeTasks(control.id, control.id))
    }

    @Test
    fun `upcoming updates when an entry is recorded`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val filter = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))

        app.observeUpcoming.sections().test {
            assertEquals(emptyList<Any>(), awaitItem())

            app.saveEntry(EntryDraft(itemId = shower.id, taskId = filter.id, date = d("25-05-2026")))

            var sections = awaitItem()
            while (sections.isEmpty()) sections = awaitItem()
            val section = sections.single()
            assertEquals(cl.francisco.bitacora.domain.schedule.UpcomingGroup.NEXT_7_DAYS, section.group)
            assertEquals("Cambio de filtro", section.reminders.single().title)
            assertEquals(d("25-11-2026"), section.reminders.single().due.date)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
