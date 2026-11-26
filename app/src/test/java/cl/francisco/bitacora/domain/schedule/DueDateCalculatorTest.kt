package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class DueDateCalculatorTest {

    private fun plus(date: String, value: Int, unit: IntervalUnit) =
        DueDateCalculator.plus(d(date), TimeInterval(value, unit))

    @Test
    fun `months clamp to the last valid day`() {
        assertEquals(d("28-02-2027"), plus("31-08-2026", 6, IntervalUnit.MONTHS))
        assertEquals(d("29-02-2028"), plus("31-01-2028", 1, IntervalUnit.MONTHS))
    }

    @Test
    fun `years from a leap day clamp to 28 February`() {
        assertEquals(d("28-02-2029"), plus("29-02-2028", 1, IntervalUnit.YEARS))
    }

    @Test
    fun `days and weeks`() {
        assertEquals(d("20-07-2026"), plus("10-07-2026", 10, IntervalUnit.DAYS))
        assertEquals(d("24-07-2026"), plus("10-07-2026", 2, IntervalUnit.WEEKS))
        assertEquals(d("01-01-2027"), plus("31-12-2026", 1, IntervalUnit.DAYS))
        assertEquals(d("10-01-2027"), plus("10-07-2026", 6, IntervalUnit.MONTHS))
    }

    @Test
    fun `last entry is the latest date, ties broken by createdAt`() {
        val older = entry(1, "10-07-2026", createdAt = 5)
        val sameDayEarlier = entry(2, "15-07-2026", createdAt = 1)
        val sameDayLater = entry(3, "15-07-2026", createdAt = 2)
        assertEquals(sameDayLater, DueDateCalculator.lastEntry(listOf(sameDayLater, older, sameDayEarlier)))
        assertNull(DueDateCalculator.lastEntry(emptyList()))
    }

    @Test
    fun `due date is null without a time interval`() {
        assertNull(DueDateCalculator.dueDate(entry(1, "10-07-2026"), null))
    }

    @Test
    fun `due meter uses the entry's own reading`() {
        val last = entry(7, "10-07-2026")
        val readings = listOf(
            reading(itemValue = 40_000, date = "10-01-2026"),
            reading(itemValue = 45_400, date = "10-07-2026", entryId = 7),
        )
        assertEquals(55_400L, DueDateCalculator.dueMeter(last, 10_000, readings))
    }

    @Test
    fun `without its own reading uses the latest reading on or before the entry`() {
        val last = entry(7, "10-07-2026")
        val readings = listOf(
            reading(itemValue = 40_000, date = "10-01-2026"),
            reading(itemValue = 45_000, date = "10-07-2026"),
            reading(itemValue = 48_000, date = "01-08-2026"),
        )
        assertEquals(55_000L, DueDateCalculator.dueMeter(last, 10_000, readings))
    }

    @Test
    fun `due meter is null without readings or without a meter interval`() {
        val last = entry(7, "10-07-2026")
        assertNull(DueDateCalculator.dueMeter(last, 10_000, emptyList()))
        assertNull(DueDateCalculator.dueMeter(last, 10_000, listOf(reading(50_000, "01-08-2026"))))
        assertNull(DueDateCalculator.dueMeter(last, null, listOf(reading(40_000, "10-01-2026"))))
    }

    private fun entry(id: Long, date: String, createdAt: Long = 0) = Entry(
        id = id,
        itemId = 1,
        taskId = 1,
        date = d(date),
        createdAt = Instant.ofEpochMilli(createdAt),
    )

    private fun reading(itemValue: Long, date: String, entryId: Long? = null) =
        MeterReading(itemId = 1, entryId = entryId, date = d(date), value = itemValue)
}
