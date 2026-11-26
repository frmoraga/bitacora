package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RF-17 and RF-18. Today is 19-11-2026. */
class MeterSummaryTest {

    private val today = d("19-11-2026")
    private val car = Item(id = 1, categoryId = 1, name = "Auto", meterUnit = "km")
    private val vehicles = Category(id = 1, name = "Vehículos", emoji = "🚗")
    private val oil = Task(
        id = 1,
        itemId = 1,
        name = "Cambio de aceite",
        recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000),
        advanceDays = 14,
    )

    private fun reading(value: Long, date: String) = MeterReading(itemId = 1, date = d(date), value = value)

    @Test
    fun `a reading is old after 30 days, and no reading at all also asks for one`() {
        assertTrue(MeterSummary.isStale(null, today))
        // October has 31 days: 20-10 is 30 days before 19-11, 19-10 is 31.
        assertFalse(MeterSummary.isStale(reading(45_400, "20-10-2026"), today))
        assertTrue(MeterSummary.isStale(reading(45_400, "19-10-2026"), today))
    }

    @Test
    fun `the summary lists readings newest first with the usage rate`() {
        val summary = MeterSummary.of(
            unit = "km",
            readings = listOf(reading(45_400, "10-07-2026"), reading(40_000, "10-01-2026")),
            byMeterPending = true,
            today = today,
        )
        assertEquals(listOf(45_400L, 40_000L), summary.readings.map { it.value })
        assertEquals(45_400L, summary.last?.value)
        assertEquals(29.83, requireNotNull(summary.usage).perDay, 0.01)
        assertTrue(summary.needsUpdate)
    }

    @Test
    fun `an old reading only matters with a pending reminder by meter`() {
        val old = listOf(reading(45_400, "10-07-2026"))
        assertFalse(MeterSummary.of("km", old, byMeterPending = false, today = today).needsUpdate)
        val empty = MeterSummary.of("km", emptyList(), byMeterPending = false, today = today)
        assertNull(empty.last)
        assertNull(empty.usage)
        assertFalse(empty.needsUpdate)
    }

    @Test
    fun `an Upcoming card asks for the km only for automatic reminders by meter`() {
        val auto = Reminder(id = 1, itemId = 1, taskId = 1, source = ReminderSource.AUTO, dueDate = d("10-01-2027"), dueMeter = 55_400, advanceDays = 14)
        fun upcoming(reminder: Reminder, task: Task?, readings: List<MeterReading>) =
            UpcomingAssembler.build(today, reminder, car, vehicles, task, readings)

        assertTrue(upcoming(auto, oil, listOf(reading(45_400, "10-07-2026"))).needsMeterUpdate(today))
        assertFalse(upcoming(auto, oil, listOf(reading(49_000, "01-11-2026"))).needsMeterUpdate(today))
        // By meter but without any reading (the entries had no km): asks for the first one.
        assertTrue(upcoming(auto.copy(dueMeter = null), oil, emptyList()).needsMeterUpdate(today))

        val byTime = oil.copy(recurrence = Recurrence(TimeInterval(12, IntervalUnit.MONTHS)))
        assertFalse(upcoming(auto.copy(dueMeter = null), byTime, emptyList()).needsMeterUpdate(today))
        val manual = Reminder(itemId = 1, source = ReminderSource.MANUAL, title = "Revisión técnica", dueDate = d("01-12-2026"), advanceDays = 7)
        assertFalse(upcoming(manual, null, emptyList()).needsMeterUpdate(today))
    }
}
