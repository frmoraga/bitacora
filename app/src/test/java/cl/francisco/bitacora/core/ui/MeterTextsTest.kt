package cl.francisco.bitacora.core.ui

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.core.notifications.dayNoticeText
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.NoticeType
import cl.francisco.bitacora.domain.schedule.EffectiveDateCalculator
import cl.francisco.bitacora.domain.schedule.MeterProjection
import cl.francisco.bitacora.domain.schedule.MeterSummary
import cl.francisco.bitacora.domain.schedule.UpcomingAssembler
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Meter texts of section 9 and SPEC §8 ("Con km"), with the oil change of SPEC §5.4. */
@RunWith(AndroidJUnit4::class)
class MeterTextsTest {

    private val resources: Resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val today = d("19-11-2026")
    private val oil = Reminder(
        itemId = 1,
        taskId = 1,
        source = ReminderSource.AUTO,
        dueDate = d("10-01-2027"),
        dueMeter = 55_400,
        advanceDays = 14,
    )

    private fun reading(value: Long, date: String) = MeterReading(itemId = 1, date = d(date), value = value)

    private fun left(unit: String, on: String, vararg readings: MeterReading, reminder: Reminder = oil) =
        resources.meterLeftText(EffectiveDateCalculator.calculate(reminder, readings.toList()), unit, d(on))

    @Test
    fun `km left are approximate when they come from the usage rate`() {
        // Normal use, ~29,8 km a day since 10-07-2026: about 49.338 km today.
        assertEquals("faltan ~6.062 km", left("km", "19-11-2026", reading(40_000, "10-01-2026"), reading(45_400, "10-07-2026")))
        // A single reading: nothing to estimate.
        assertEquals("faltan 10.000 km", left("km", "19-11-2026", reading(45_400, "10-07-2026")))
    }

    @Test
    fun `once the due km is reached the text says where the meter is`() {
        // Intense use, 60 km a day: ~57.040 km by 20-01-2027.
        assertEquals(
            "~57.040 km estimados",
            left("km", "20-01-2027", reading(34_540, "10-01-2026"), reading(45_400, "10-07-2026")),
        )
        // Read today: a fact, not an estimate.
        assertEquals("55.600 km registrados", left("km", "19-11-2026", reading(45_400, "10-07-2026"), reading(55_600, "19-11-2026")))
        val generator = oil.copy(dueMeter = 1_200)
        assertEquals("1.250 h registradas", left("h", "19-11-2026", reading(1_250, "19-11-2026"), reminder = generator))
    }

    @Test
    fun `no km text without a due km or a reading`() {
        assertNull(left("km", "19-11-2026", reading(45_400, "10-07-2026"), reminder = oil.copy(dueMeter = null)))
        assertNull(left("km", "19-11-2026", reminder = oil))
    }

    @Test
    fun `usage per day`() {
        fun usage(increase: Long, days: Long) = MeterProjection.Usage(
            first = MeterReading(itemId = 1, date = d("01-01-2026"), value = 0),
            last = MeterReading(itemId = 1, date = d("01-01-2026").plusDays(days), value = increase),
        )
        assertEquals("~30 km/día", resources.meterUsageText(usage(5_400, 181), "km"))
        assertEquals("~2,5 h/día", resources.meterUsageText(usage(25, 10), "h"))
        assertEquals("~0,25 h/día", resources.meterUsageText(usage(5, 20), "h"))
    }

    @Test
    fun `meter summary and the request for a new reading`() {
        val readings = listOf(reading(40_000, "10-01-2026"), reading(45_400, "10-07-2026"))
        val summary = MeterSummary.of("km", readings, byMeterPending = true, today = today)
        assertEquals("45.400 km · actualizado hace 4 meses · ~30 km/día", resources.meterSummaryText(summary, today))
        assertEquals(
            "45.400 km · actualizado hoy",
            resources.meterSummaryText(MeterSummary.of("km", listOf(reading(45_400, "19-11-2026")), false, today), today),
        )
        assertEquals("Sin lecturas todavía", resources.meterSummaryText(MeterSummary.of("km", emptyList(), false, today), today))

        assertEquals(
            "Actualiza el kilometraje: la última lectura es de hace 4 meses",
            resources.meterStaleText(d("10-07-2026"), "km", today),
        )
        assertEquals("Anota el kilometraje actual para estimar la fecha", resources.meterStaleText(null, "km", today))
        assertEquals("Anota las horas de uso actuales para estimar la fecha", resources.meterStaleText(null, "h", today))
    }

    @Test
    fun `labels follow the unit`() {
        assertEquals("Actualizar km", resources.meterUpdateLabel("km"))
        assertEquals("Actualizar horas", resources.meterUpdateLabel("h"))
        assertEquals("Actualizar contador", resources.meterUpdateLabel("ciclos"))
        assertEquals("Kilometraje", resources.meterFieldLabel("km"))
        assertEquals("Horas de uso", resources.meterFieldLabel("h"))
        assertEquals("Contador", resources.meterFieldLabel("ciclos"))
    }

    @Test
    fun `notices by km add the km left`() {
        val car = Item(id = 1, categoryId = 1, name = "Auto", emoji = "🚗", meterUnit = "km")
        val task = Task(
            id = 1,
            itemId = 1,
            name = "Cambio de aceite",
            recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000),
            advanceDays = 14,
        )
        val readings = listOf(reading(34_540, "10-01-2026"), reading(45_400, "10-07-2026"))
        val day = d("10-12-2026")
        val upcoming = UpcomingAssembler.build(day, oil, car, Category(id = 1, name = "Vehículos", emoji = "🚗"), task, readings)

        // Intense use: due by km on 24-12-2026, ~54.580 km on 10-12-2026.
        assertEquals("Vence el 24-12-2026, en 14 días · faltan ~820 km", resources.dayNoticeText(upcoming, NoticeType.ADVANCE, day))
        // Without km the text stays as in phase 4.
        val byTime = UpcomingAssembler.build(day, oil.copy(dueMeter = null), car.copy(meterUnit = null), Category(id = 1, name = "Vehículos", emoji = "🚗"), task, emptyList())
        assertEquals("Vence el 10-01-2027, en 1 mes", resources.dayNoticeText(byTime, NoticeType.ADVANCE, day))
    }
}
