package cl.francisco.bitacora.feature.tasks

import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.core.ui.taskScheduleText
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.NoticePreview
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

/** The sentences of phase 12 with the real Spanish resources. Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class NoticePreviewTextTest {

    private val resources: Resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private val today = d("19-11-2026")
    private val threeMonths = Recurrence(TimeInterval(3, IntervalUnit.MONTHS))

    private fun text(
        recurrence: Recurrence = threeMonths,
        advanceDays: Int = 7,
        repeatOverdue: Boolean = true,
        lastEntry: LocalDate? = null,
        settingsRepeat: Int = 7,
        remindersEnabled: Boolean = true,
    ): String {
        val preview = NoticePreview.of(
            recurrence, remindersEnabled, advanceDays, repeatOverdue, lastEntry, today, settingsRepeat, LocalTime.of(9, 0),
        )
        return resources.noticePreviewText(preview, "km")
    }

    @Test
    fun `from the last entry, with advance notice and repetition`() = assertEquals(
        "Toca el 10-12-2026. Te avisaré el 03-12-2026 (7 días antes) y ese mismo día, a las 09:00. " +
            "Si se te pasa, te volveré a avisar cada 7 días hasta que lo anotes.",
        text(lastEntry = d("10-09-2026")),
    )

    @Test
    fun `without entries it starts from today`() = assertEquals(
        "Si lo haces hoy, tocará de nuevo el 19-02-2027. Te avisaré el 12-02-2027 (7 días antes) y ese mismo día, " +
            "a las 09:00. Si se te pasa, no volveré a avisar.",
        text(repeatOverdue = false),
    )

    @Test
    fun `on the day only, or with the advance window already open`() {
        assertEquals(
            "Toca el 10-12-2026. Te avisaré ese día a las 09:00. Si se te pasa, te volveré a avisar cada día hasta que lo anotes.",
            text(advanceDays = 0, lastEntry = d("10-09-2026"), settingsRepeat = 1),
        )
        assertEquals(
            "Toca el 10-12-2026. Te avisaré ese día a las 09:00. Si se te pasa, no volveré a avisar.",
            text(advanceDays = 30, lastEntry = d("10-09-2026"), settingsRepeat = 0),
        )
    }

    @Test
    fun `today and overdue`() {
        assertEquals(
            "Toca hoy. Si se te pasa, te volveré a avisar cada 7 días hasta que lo anotes.",
            text(lastEntry = d("19-08-2026")),
        )
        assertEquals("Venció el 01-11-2026. No volveré a avisar.", text(lastEntry = d("01-08-2026"), repeatOverdue = false))
        assertEquals(
            "Venció el 01-11-2026. Te volveré a avisar cada 7 días hasta que lo anotes.",
            text(lastEntry = d("01-08-2026")),
        )
    }

    @Test
    fun `by meter`() {
        assertEquals(
            "Te avisaré 14 días antes de sumar 10.000 km desde la última vez, según tu ritmo de uso. " +
                "Si se te pasa, te volveré a avisar cada 7 días hasta que lo anotes.",
            text(recurrence = Recurrence(meter = 10_000), advanceDays = 14),
        )
        assertEquals(
            "Toca el 10-03-2027. Te avisaré el 24-02-2027 (14 días antes) y ese mismo día, a las 09:00. " +
                "Si sumas 10.000 km antes de esa fecha, te avisaré antes. " +
                "Si se te pasa, te volveré a avisar cada 7 días hasta que lo anotes.",
            text(
                recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), 10_000),
                advanceDays = 14,
                lastEntry = d("10-09-2026"),
            ),
        )
    }

    @Test
    fun `reminders off`() =
        assertEquals("No te avisaré, pero en el elemento verás cuándo toca.", text(remindersEnabled = false))

    @Test
    fun `the card line joins the repetition and the notice`() {
        assertEquals("Cada 3 meses · aviso 7 días antes", resources.taskScheduleText(threeMonths, null, 7))
        assertEquals("Cada año · aviso 1 día antes", resources.taskScheduleText(Recurrence(TimeInterval(1, IntervalUnit.YEARS)), null, 1))
        assertEquals("Cada 3 meses · aviso el mismo día", resources.taskScheduleText(threeMonths, null, 0))
        assertEquals("Cada 3 meses · sin avisos", resources.taskScheduleText(threeMonths, null, 7, remindersEnabled = false))
        assertEquals(null, resources.taskScheduleText(Recurrence.NONE, null, 7))
    }
}
