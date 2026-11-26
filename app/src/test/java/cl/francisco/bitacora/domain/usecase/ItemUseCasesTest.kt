package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.ItemDeletionSummary
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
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
class ItemUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var saveItem: SaveItem
    private lateinit var setItemArchived: SetItemArchived
    private lateinit var deleteItem: DeleteItem
    private lateinit var observeItemList: ObserveItemList
    private lateinit var observeItemDetail: ObserveItemDetail

    @Before
    fun setUp() {
        app = TestApp()
        saveItem = app.saveItem
        setItemArchived = app.setItemArchived
        deleteItem = app.deleteItem
        observeItemList = ObserveItemList(app.items, app.categories, app.entries)
        observeItemDetail = app.observeItemDetail
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun `items need a name of up to 60 characters, a category and one emoji`() = runTest {
        assertEquals(
            SaveItemResult.Invalid(setOf(ItemError.NAME_REQUIRED, ItemError.CATEGORY_REQUIRED, ItemError.EMOJI_TOO_LONG)),
            saveItem(ItemDraft(categoryId = null, name = "   ", emoji = "🚿".repeat(9))),
        )
        assertEquals(
            SaveItemResult.Invalid(setOf(ItemError.NAME_TOO_LONG)),
            saveItem(ItemDraft(categoryId = app.categoryId("Hogar"), name = "x".repeat(61))),
        )
        // 60 accented characters are fine.
        assertTrue(saveItem(ItemDraft(categoryId = app.categoryId("Hogar"), name = "á".repeat(60))) is SaveItemResult.Saved)
        assertEquals(
            SaveItemResult.Invalid(setOf(ItemError.CATEGORY_REQUIRED)),
            saveItem(ItemDraft(categoryId = 999, name = "Auto")),
        )
    }

    @Test
    fun `blank emoji and notes are stored as null and edits keep the archived flag`() = runTest {
        val created = saveItem(
            ItemDraft(categoryId = app.categoryId("Vehículos"), name = "  Auto ", emoji = " ", notes = "", meterUnit = " km "),
        ) as SaveItemResult.Saved
        assertTrue(created.created)
        val car = requireNotNull(app.items.get(created.itemId))
        assertEquals("Auto", car.name)
        assertNull(car.emoji)
        assertNull(car.notes)
        assertEquals("km", car.meterUnit)

        app.items.update(car.copy(archived = true))
        val edited = saveItem(
            ItemDraft(itemId = car.id, categoryId = car.categoryId, name = "Auto familiar", emoji = "🚙", meterUnit = "km"),
        ) as SaveItemResult.Saved
        assertFalse(edited.created)
        val after = requireNotNull(app.items.get(car.id))
        assertEquals("Auto familiar", after.name)
        assertEquals("🚙", after.emoji)
        assertEquals("km", after.meterUnit)
        assertTrue(after.archived)
        assertEquals(car.createdAt, after.createdAt)
    }

    @Test
    fun `the meter unit is km, h or free text up to 10 characters`() = runTest {
        val vehicles = app.categoryId("Vehículos")
        assertEquals(
            SaveItemResult.Invalid(setOf(ItemError.METER_UNIT_REQUIRED)),
            saveItem(ItemDraft(categoryId = vehicles, name = "Moto", meterUnit = "  ")),
        )
        assertEquals(
            SaveItemResult.Invalid(setOf(ItemError.METER_UNIT_TOO_LONG)),
            saveItem(ItemDraft(categoryId = vehicles, name = "Moto", meterUnit = "x".repeat(11))),
        )
        val washer = saveItem(ItemDraft(categoryId = app.categoryId("Hogar"), name = "Lavadora", meterUnit = "lavados")) as SaveItemResult.Saved
        assertEquals("lavados", app.items.get(washer.itemId)?.meterUnit)
    }

    @Test
    fun `the unit cannot change once there are readings, and the meter cannot go while a task repeats by it`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        fun edit(unit: String?) = ItemDraft(itemId = car.id, categoryId = car.categoryId, name = car.name, meterUnit = unit)

        // No readings yet: the unit can change freely.
        assertTrue(saveItem(edit("h")) is SaveItemResult.Saved)
        assertTrue(saveItem(edit("km")) is SaveItemResult.Saved)

        // A task by km keeps the meter, even without readings.
        val rotation = app.newTask(car, "Rotación de neumáticos", Recurrence(meter = 10_000))
        assertEquals(SaveItemResult.Invalid(setOf(ItemError.METER_IN_USE)), saveItem(edit(null)))
        app.tasks.update(rotation.copy(recurrence = Recurrence.NONE))
        assertTrue(saveItem(edit(null)) is SaveItemResult.Saved)
        assertTrue(saveItem(edit("km")) is SaveItemResult.Saved)

        // With readings, the unit is locked; saving it unchanged is fine.
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-07-2026"), value = 45_400))
        assertEquals(SaveItemResult.Invalid(setOf(ItemError.METER_UNIT_LOCKED)), saveItem(edit("h")))
        assertEquals(SaveItemResult.Invalid(setOf(ItemError.METER_UNIT_LOCKED)), saveItem(edit(null)))
        assertTrue(saveItem(edit("km")) is SaveItemResult.Saved)
        assertEquals("km", app.items.get(car.id)?.meterUnit)
    }

    @Test
    fun `archiving hides the item and its reminders, unarchiving brings them back`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))

        assertTrue(setItemArchived(dentist.id, archived = true))
        assertEquals(emptyList<Any>(), app.observeUpcoming().first())
        assertEquals(emptyList<Any>(), ObserveItemList.sections(observeItemList().first(), "", null, showArchived = false))

        setItemArchived(dentist.id, archived = false)
        assertEquals(1, app.observeUpcoming().first().size)
        assertFalse(setItemArchived(999, archived = true))
    }

    @Test
    fun `deleting an item reports and removes entries and attachment files`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        val saved = app.saveEntry(EntryDraft(itemId = car.id, taskName = "Choque", date = d("01-11-2026"))) as SaveEntryResult.Saved
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Lavado", date = d("02-11-2026")))
        app.attachments.insert(
            Attachment(entryId = saved.entryId, fileName = "parte.pdf", displayName = "Parte.pdf", mimeType = Attachment.MIME_PDF, sizeBytes = 10),
        )

        assertEquals(ItemDeletionSummary(entries = 2, attachments = 1), deleteItem.summary(car.id))
        assertTrue(deleteItem(car.id))

        assertNull(app.items.get(car.id))
        assertEquals(listOf("parte.pdf"), app.attachmentFiles.deleted)
        assertNull(deleteItem.summary(car.id))
        assertFalse(deleteItem(car.id))
    }

    @Test
    fun `the list shows each item's latest entry`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val car = app.newItem("Auto", "Vehículos")
        app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Cambio de filtro", date = d("01-05-2026")))
        app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Limpieza", date = d("19-07-2026")))

        val data = observeItemList().first()
        assertEquals("Limpieza", data.lastActivities[shower.id]?.taskName)
        assertEquals(d("19-07-2026"), data.lastActivities[shower.id]?.date)
        assertNull(data.lastActivities[car.id])
    }

    @Test
    fun `the detail lists tasks done most recently first and the history newest first`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        app.newTask(dentist, "Radiografía")
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-03-2026")))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Limpieza", date = d("01-06-2026")))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-09-2026")))

        val detail = requireNotNull(observeItemDetail(dentist.id).first())
        assertEquals(listOf("Control", "Limpieza", "Radiografía"), detail.tasks.map { it.task.name })
        assertEquals(listOf(2, 1, 0), detail.tasks.map { it.entryCount })
        assertEquals(listOf(d("01-09-2026"), d("01-06-2026"), d("01-03-2026")), detail.entries.map { it.date })
        assertEquals(detail.tasks, detail.otherTasks)

        app.items.delete(dentist.id)
        assertNull(observeItemDetail(dentist.id).first())
    }

    @Test
    fun `places used before come most recent first without repeats`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-03-2026"), place = "Clínica Dávila"))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-06-2026"), place = "Consulta Dra. Pérez"))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-09-2026"), place = "Clínica Dávila"))

        assertEquals(listOf("Clínica Dávila", "Consulta Dra. Pérez"), app.entries.observePlaces().first())
    }
}
