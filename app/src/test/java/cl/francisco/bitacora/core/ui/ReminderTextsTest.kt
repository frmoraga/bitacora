package cl.francisco.bitacora.core.ui

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class ReminderTextsTest {

    private val resources: Resources = ApplicationProvider.getApplicationContext<Context>().resources
    private val today = d("19-11-2026")

    @Test
    fun `repetition texts`() {
        fun text(recurrence: Recurrence) = resources.recurrenceText(recurrence, "km")
        assertEquals("Cada 6 meses", text(Recurrence(TimeInterval(6, IntervalUnit.MONTHS))))
        assertEquals("Cada mes", text(Recurrence(TimeInterval(1, IntervalUnit.MONTHS))))
        assertEquals("Cada 2 semanas", text(Recurrence(TimeInterval(2, IntervalUnit.WEEKS))))
        assertEquals("Cada año", text(Recurrence(TimeInterval(1, IntervalUnit.YEARS))))
        assertEquals("Cada 10.000 km", text(Recurrence(meter = 10_000)))
        assertEquals("Cada 6 meses o 10.000 km", text(Recurrence(TimeInterval(6, IntervalUnit.MONTHS), 10_000)))
        assertNull(text(Recurrence.NONE))
    }

    @Test
    fun `due texts with and without time`() {
        assertEquals("en 12 días · 01-12-2026", resources.dueText(d("01-12-2026"), null, today))
        assertEquals("mañana · 15:30", resources.dueText(d("20-11-2026"), LocalTime.of(15, 30), today))
        assertEquals("hoy · 09:00", resources.dueText(today, LocalTime.of(9, 0), today))
        assertEquals("en 16 días · 05-12-2026 · 15:30", resources.dueText(d("05-12-2026"), LocalTime.of(15, 30), today))
        assertEquals("hace 9 días · 10-11-2026", resources.dueText(d("10-11-2026"), null, today))
    }

    @Test
    fun `status is always text`() {
        assertEquals("Vencido", resources.statusLabel(ReminderStatus.OVERDUE))
        assertEquals("Vence hoy", resources.statusLabel(ReminderStatus.DUE_TODAY))
        assertEquals("Pronto", resources.statusLabel(ReminderStatus.SOON))
        assertEquals("Al día", resources.statusLabel(ReminderStatus.UP_TO_DATE))
        assertEquals("Sin fecha estimada", resources.statusLabel(ReminderStatus.NO_ESTIMATE))
    }

    @Test
    fun `unit chips agree with the number`() {
        assertEquals("mes", resources.intervalUnitLabel(IntervalUnit.MONTHS, 1))
        assertEquals("meses", resources.intervalUnitLabel(IntervalUnit.MONTHS, 6))
        assertEquals("días", resources.intervalUnitLabel(IntervalUnit.DAYS, 10))
    }
}
