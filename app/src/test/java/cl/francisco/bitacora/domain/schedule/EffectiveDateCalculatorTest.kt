package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two cases of SPEC §5.4: oil change "every 6 months or 10,000 km" on 10-07-2026 at 45,400 km. */
class EffectiveDateCalculatorTest {

    private val oilChange = Reminder(
        itemId = 1,
        taskId = 1,
        source = ReminderSource.AUTO,
        dueDate = d("10-01-2027"),
        dueMeter = 55_400,
        advanceDays = 14,
    )

    private fun reading(value: Long, date: String) = MeterReading(itemId = 1, date = d(date), value = value)

    @Test
    fun `normal use - the date wins`() {
        val due = EffectiveDateCalculator.calculate(
            oilChange,
            listOf(reading(40_000, "10-01-2026"), reading(45_400, "10-07-2026")),
        )
        assertEquals(d("10-01-2027"), due.timeDate)
        assertEquals(d("11-06-2027"), due.meterDate)
        assertEquals(d("10-01-2027"), due.date)
        assertFalse(due.meterWins)
        // On the day of the last reading the km left are exact.
        assertEquals(10_000L, due.remainingMeter(d("10-07-2026")))
        assertFalse(due.isMeterEstimated(d("10-07-2026")))
    }

    @Test
    fun `intense use - the km wins`() {
        val due = EffectiveDateCalculator.calculate(
            oilChange,
            listOf(reading(34_540, "10-01-2026"), reading(45_400, "10-07-2026")),
        )
        assertEquals(d("24-12-2026"), due.meterDate)
        assertEquals(d("24-12-2026"), due.date)
        assertTrue(due.meterWins)
    }

    @Test
    fun `km only and no projection - no estimated date but km left are known`() {
        val kmOnly = oilChange.copy(dueDate = null)
        val due = EffectiveDateCalculator.calculate(kmOnly, listOf(reading(45_400, "10-07-2026")))
        assertNull(due.date)
        // Without a usage rate there is nothing to estimate: the last reading counts.
        assertEquals(10_000L, due.remainingMeter(d("19-11-2026")))
        assertFalse(due.isMeterEstimated(d("19-11-2026")))
    }

    @Test
    fun `km left are estimated from the usage rate`() {
        val due = EffectiveDateCalculator.calculate(
            oilChange,
            listOf(reading(34_540, "10-01-2026"), reading(45_400, "10-07-2026")),
        )
        // 60 km a day for 132 days since the last reading: ~53.320 km on 19-11-2026.
        assertEquals(53_320L, due.estimatedMeter(d("19-11-2026")))
        assertEquals(2_080L, due.remainingMeter(d("19-11-2026")))
        assertTrue(due.isMeterEstimated(d("19-11-2026")))
        // The estimate reaches the due km exactly on the projected date, not a day before.
        assertEquals(40L, due.remainingMeter(d("23-12-2026")))
        assertEquals(-20L, due.remainingMeter(d("24-12-2026")))
    }

    @Test
    fun `time only uses the due date`() {
        val timeOnly = oilChange.copy(dueMeter = null)
        val due = EffectiveDateCalculator.calculate(timeOnly, emptyList())
        assertEquals(d("10-01-2027"), due.date)
        assertNull(due.remainingMeter(d("19-11-2026")))
    }

    @Test
    fun `manual reminders use the date the user set`() {
        val manual = Reminder(
            itemId = 1,
            source = ReminderSource.MANUAL,
            title = "Hora al dentista",
            dueDate = d("05-12-2026"),
            advanceDays = 1,
        )
        assertEquals(d("05-12-2026"), EffectiveDateCalculator.calculate(manual, emptyList()).date)
    }
}
