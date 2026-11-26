package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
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

/** Meter readings (RF-16 to RF-18). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class MeterUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var car: Item
    private lateinit var oil: Task

    @Before
    fun setUp() = runTest {
        app = TestApp()
        car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        oil = app.newTask(car, "Cambio de aceite", Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000), advanceDays = 14)
    }

    @After
    fun tearDown() = app.close()

    private suspend fun handReading(value: Long, date: String): Long =
        (app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d(date), value = value)) as SaveMeterReadingResult.Saved).readingId

    @Test
    fun `a new reading also touches the reminders by meter, whose projected date moves`() = runTest {
        app.saveEntry(EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), meterValue = 45_400))
        val auto = requireNotNull(app.autoReminder(oil))
        app.changes.batches.clear()

        handReading(49_000, "01-11-2026")

        // Same due km, new projection: its visible notice goes (SPEC §16).
        assertEquals(55_400L, app.autoReminder(oil)?.dueMeter)
        assertEquals(setOf(auto.id), app.changes.batches.single())
    }

    @Test
    fun `deleting a reading taken by hand recalculates, the reading of an entry stays with its entry`() = runTest {
        val tires = app.newTask(car, "Rotación de neumáticos", Recurrence(meter = 10_000))
        val handId = handReading(40_000, "10-01-2026")
        val saved = app.saveEntry(EntryDraft(itemId = car.id, taskId = tires.id, date = d("10-07-2026"))) as SaveEntryResult.Saved
        // The entry has no km: the due km counts from the reading before it.
        assertEquals(50_000L, app.autoReminder(tires)?.dueMeter)
        val entryReading = MeterReading(itemId = car.id, entryId = saved.entryId, date = d("10-07-2026"), value = 45_400)
        val entryReadingId = app.readings.insert(entryReading)
        app.changes.batches.clear()

        assertFalse(app.deleteMeterReading(entryReadingId))
        assertTrue(app.changes.batches.isEmpty())

        assertTrue(app.deleteMeterReading(handId))
        assertNull(app.readings.get(handId))
        assertEquals(listOf(entryReadingId), app.readings.getByItem(car.id).map { it.id })
        assertEquals(55_400L, app.autoReminder(tires)?.dueMeter)
        assertTrue(requireNotNull(app.autoReminder(tires)).id in app.changes.batches.single())

        assertFalse(app.deleteMeterReading(handId))
    }

    @Test
    fun `a value lower than an earlier reading is flagged, one from a later date is not`() {
        val readings = listOf(
            MeterReading(itemId = 1, date = d("10-01-2026"), value = 40_000),
            MeterReading(itemId = 1, date = d("10-07-2026"), value = 45_400),
        )
        assertEquals(45_400L, lower(readings, "01-11-2026", 45_000)?.value)
        assertNull(lower(readings, "01-11-2026", 45_400))
        // Before July only January counts.
        assertNull(lower(readings, "01-03-2026", 41_000))
        assertEquals(40_000L, lower(readings, "01-03-2026", 39_000)?.value)
    }

    @Test
    fun `the item detail summarizes the meter and asks for a new reading when it is old`() = runTest {
        handReading(40_000, "10-01-2026")
        app.saveEntry(EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), meterValue = 45_400))

        val detail = requireNotNull(app.observeItemDetail(car.id).first())
        val meter = requireNotNull(detail.meter)
        assertEquals("km", meter.unit)
        assertEquals(45_400L, meter.last?.value)
        assertEquals(29.83, requireNotNull(meter.usage).perDay, 0.01)
        // Last reading on 10-07-2026, more than 30 days ago.
        assertTrue(meter.needsUpdate)
        assertEquals("Cambio de aceite", detail.readingTaskName(meter.readings.first()))
        assertNull(detail.readingTaskName(meter.readings.last()))

        handReading(49_000, "19-11-2026")
        assertFalse(requireNotNull(app.observeItemDetail(car.id).first()).meter!!.needsUpdate)

        // Archived items do not remind, so they do not ask either.
        app.saveEntry(EntryDraft(itemId = car.id, taskId = oil.id, date = d("19-11-2026"), meterValue = 49_000))
        app.time.today = d("01-02-2027")
        app.items.update(requireNotNull(app.items.get(car.id)).copy(archived = true))
        assertFalse(requireNotNull(app.observeItemDetail(car.id).first()).meter!!.needsUpdate)
    }

    @Test
    fun `items without a meter have no meter summary`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        assertNull(requireNotNull(app.observeItemDetail(shower.id).first()).meter)
    }

    /** Shorthand for [SaveMeterReading.higherEarlierReading] with dd-MM-yyyy dates. */
    private fun lower(readings: List<MeterReading>, date: String, value: Long) =
        SaveMeterReading.higherEarlierReading(readings, d(date), value)
}
