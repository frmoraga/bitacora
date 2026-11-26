package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeterProjectionTest {

    private fun reading(value: Long, date: String, id: Long = 0) =
        MeterReading(id = id, itemId = 1, date = d(date), value = value)

    @Test
    fun `normal use - 29,8 km per day reaches 55,400 on 11-06-2027`() {
        val readings = listOf(reading(40_000, "10-01-2026"), reading(45_400, "10-07-2026"))
        val usage = requireNotNull(MeterProjection.usage(readings))
        assertEquals(29.8, usage.perDay, 0.05)
        assertEquals(d("11-06-2027"), MeterProjection.meterDate(readings, 55_400))
    }

    @Test
    fun `intense use - 60 km per day reaches 55,400 on 24-12-2026`() {
        val readings = listOf(reading(34_540, "10-01-2026"), reading(45_400, "10-07-2026"))
        assertEquals(60.0, requireNotNull(MeterProjection.usage(readings)).perDay, 0.0001)
        assertEquals(d("24-12-2026"), MeterProjection.meterDate(readings, 55_400))
    }

    @Test
    fun `a single reading gives no projection`() {
        val readings = listOf(reading(45_400, "10-07-2026"))
        assertNull(MeterProjection.usage(readings))
        assertNull(MeterProjection.meterDate(readings, 55_400))
        assertNull(MeterProjection.meterDate(emptyList(), 55_400))
    }

    @Test
    fun `readings less than 14 days apart give no projection`() {
        val readings = listOf(reading(45_000, "01-07-2026"), reading(45_400, "14-07-2026"))
        assertNull(MeterProjection.usage(readings))
        assertNull(MeterProjection.meterDate(readings, 55_400))
    }

    @Test
    fun `exactly 14 days apart is enough`() {
        val readings = listOf(reading(45_000, "01-07-2026"), reading(45_420, "15-07-2026"))
        assertEquals(30.0, requireNotNull(MeterProjection.usage(readings)).perDay, 0.0001)
    }

    @Test
    fun `a value that goes down gives no projection`() {
        val readings = listOf(reading(46_000, "10-01-2026"), reading(45_400, "10-07-2026"))
        assertNull(MeterProjection.usage(readings))
        assertNull(MeterProjection.meterDate(readings, 55_400))
    }

    @Test
    fun `km already reached gives the date of the first reading that reached it`() {
        val readings = listOf(
            reading(45_400, "10-07-2026"),
            reading(55_900, "20-12-2026"),
            reading(57_000, "10-01-2027"),
        )
        assertEquals(d("20-12-2026"), MeterProjection.meterDate(readings, 55_400))
    }

    @Test
    fun `km already reached does not need a usage rate`() {
        // Ten days apart: no rate, but the value was already reached.
        val readings = listOf(reading(45_400, "10-07-2026"), reading(56_000, "20-07-2026"))
        assertEquals(d("20-07-2026"), MeterProjection.meterDate(readings, 55_400))
    }

    @Test
    fun `readings older than the 365 day window are ignored`() {
        val readings = listOf(
            reading(1_000, "01-01-2024"),
            reading(20_000, "01-06-2025"),
            reading(30_950, "01-06-2026"),
        )
        val usage = requireNotNull(MeterProjection.usage(readings))
        assertEquals(d("01-06-2025"), usage.first.date)
        assertEquals(30.0, usage.perDay, 0.0001)
    }

    @Test
    fun `with fewer than 2 readings in the window the latest one before it is added`() {
        val readings = listOf(
            reading(1_000, "01-01-2024"),
            reading(10_000, "01-06-2024"),
            reading(31_900, "01-06-2026"),
        )
        val usage = requireNotNull(MeterProjection.usage(readings))
        assertEquals(d("01-06-2024"), usage.first.date)
        assertEquals(730L, usage.spanDays)
        assertEquals(30.0, usage.perDay, 0.0001)
    }

    @Test
    fun `the estimate adds the usage rate for the days since the last reading`() {
        val readings = listOf(reading(40_000, "10-01-2026"), reading(45_400, "10-07-2026"))
        val usage = MeterProjection.usage(readings)
        val last = readings.last()
        // 5.400 km in 181 days, for 132 days: 3.938,1 rounded down.
        assertEquals(49_338L, MeterProjection.estimate(last, usage, d("19-11-2026")))
        // No rate, the reading's own day or an earlier day: the reading itself.
        assertEquals(45_400L, MeterProjection.estimate(last, null, d("19-11-2026")))
        assertEquals(45_400L, MeterProjection.estimate(last, usage, d("10-07-2026")))
        assertEquals(45_400L, MeterProjection.estimate(last, usage, d("01-07-2026")))
    }

    @Test
    fun `same-day readings sort the higher value last`() {
        val readings = listOf(
            reading(40_000, "10-01-2026"),
            reading(45_400, "10-07-2026", id = 2),
            reading(45_000, "10-07-2026", id = 3),
        )
        assertEquals(45_400L, MeterProjection.sorted(readings).last().value)
    }
}
