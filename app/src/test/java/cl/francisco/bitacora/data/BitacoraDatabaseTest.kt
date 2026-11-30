package cl.francisco.bitacora.data

import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.SaveEntryResult
import cl.francisco.bitacora.domain.usecase.SaveTaskResult
import cl.francisco.bitacora.domain.usecase.TaskDraft
import cl.francisco.bitacora.domain.usecase.TaskError
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Database tests of SPEC §14, on an in-memory Room database. */
@RunWith(AndroidJUnit4::class)
class BitacoraDatabaseTest {

    private lateinit var app: TestApp

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun `seeds the default categories with Salud as sensitive`() = runTest {
        val categories = app.categories.getAll()
        assertEquals(
            listOf(
                "Hogar", "Vehículos", "Salud", "Mascotas", "Documentos y trámites", "Pagos y suscripciones", "Tecnología", "Jardín y plantas", "Cuidado personal", "Deporte", "Otros",
            ),
            categories.map { it.name },
        )
        assertEquals(listOf("Salud"), categories.filter { it.isSensitive }.map { it.name })
        assertTrue(categories.all { it.emoji.isNotBlank() })
    }

    @Test
    fun `deleting an item cascades to tasks, entries, readings, reminders and attachments`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        val oil = app.newTask(car, "Cambio de aceite", Recurrence(TimeInterval(6, IntervalUnit.MONTHS), 10_000))
        val saved = app.saveEntry(
            EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), meterValue = 45_400),
        ) as SaveEntryResult.Saved
        app.attachments.insert(
            Attachment(
                entryId = saved.entryId,
                fileName = "6f1c.jpg",
                displayName = "boleta.jpg",
                mimeType = Attachment.MIME_JPEG,
                sizeBytes = 1_024,
            ),
        )
        app.newManualReminder(car, "Revisar neumáticos", d("01-12-2026"))
        val tables = listOf("tasks", "entries", "meter_readings", "reminders", "attachments")
        assertTrue(tables.all { app.count(it) > 0 })

        app.items.delete(car.id)

        tables.forEach { assertEquals("rows left in $it", 0, app.count(it)) }
    }

    @Test
    fun `a category with items cannot be deleted`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        try {
            app.categories.delete(car.categoryId)
            fail("RESTRICT should block the delete")
        } catch (_: SQLiteConstraintException) {
            assertEquals(1, app.categories.countItems(car.categoryId))
        }
    }

    @Test
    fun `task names are unique per item ignoring case and accents`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        app.newTask(car, "Cambio de Aceite")

        try {
            app.tasks.insert(Task(itemId = car.id, name = "cambio de aceite", advanceDays = 7))
            fail("The unique index on (item_id, name_norm) should reject it")
        } catch (_: SQLiteConstraintException) {
            // Expected.
        }
        assertEquals(
            SaveTaskResult.Invalid(setOf(TaskError.DUPLICATE_NAME)),
            app.saveTask(TaskDraft(itemId = car.id, name = "CAMBIO DE ACÉITE")),
        )

        val bike = app.newItem("Moto", "Vehículos")
        assertTrue(app.saveTask(TaskDraft(itemId = bike.id, name = "Cambio de aceite")) is SaveTaskResult.Saved)
    }

    @Test
    fun `search ignores case and accents across item, task, detail, outcome and place`() = runTest {
        val doctor = app.newItem("Médico general", "Salud")
        val car = app.newItem("Auto", "Vehículos")
        app.saveEntry(EntryDraft(itemId = doctor.id, taskName = "Consulta", date = d("01-11-2026"), description = "Dolor de espalda"))
        app.saveEntry(
            EntryDraft(
                itemId = car.id,
                taskName = "Cambio de aceite",
                date = d("02-11-2026"),
                outcome = "Filtro 100% nuevo",
                place = "Taller Ñuñoa",
            ),
        )

        suspend fun search(query: String) = app.entries.search(query).first().map { it.itemId }

        assertEquals(listOf(doctor.id), search("medico"))
        assertEquals(listOf(doctor.id), search("MÉDICO"))
        assertEquals(listOf(doctor.id), search("espalda"))
        assertEquals(listOf(doctor.id), search("consulta"))
        assertEquals(listOf(car.id), search("nunoa"))
        assertEquals(listOf(car.id), search("ACEITE"))
        assertEquals(listOf(car.id), search("100%"))
        assertEquals(emptyList<Long>(), search("_"))
    }

    @Test
    fun `upcoming excludes archived items and done manual reminders`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        val physio = app.newItem("Kinesiólogo", "Salud")
        val pending = app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))
        val done = app.newManualReminder(dentist, "Control anterior", d("01-11-2026"))
        app.completeReminder(done.id)
        app.newManualReminder(physio, "Sesión", d("01-12-2026"))
        app.items.update(physio.copy(archived = true))

        assertEquals(listOf(pending.id), app.reminders.observePending().first().map { it.id })
        assertEquals(listOf(pending.id), app.observeUpcoming().first().map { it.reminder.id })
    }

    @Test
    fun `a task never has two automatic reminders`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val task = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        val first = app.saveEntry(EntryDraft(itemId = shower.id, taskId = task.id, date = d("01-03-2026"))) as SaveEntryResult.Saved
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = task.id, date = d("01-06-2026")))
        app.saveEntry(EntryDraft(entryId = first.entryId, itemId = shower.id, taskId = task.id, date = d("01-09-2026")))
        app.saveTask(TaskDraft(taskId = task.id, itemId = shower.id, name = task.name, recurrence = Recurrence(TimeInterval(3, IntervalUnit.MONTHS))))
        assertEquals(1, app.reminders.getAutoForTask(task.id).size)

        // A duplicate written by mistake is repaired by the next recalculation.
        app.reminders.insert(requireNotNull(app.autoReminder(task)).copy(id = 0))
        assertEquals(2, app.reminders.getAutoForTask(task.id).size)
        app.transaction.inTransaction { app.recalculate.forTask(task.id) }
        assertEquals(1, app.reminders.getAutoForTask(task.id).size)
    }
}
