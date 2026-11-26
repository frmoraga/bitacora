package cl.francisco.bitacora.feature.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.hasStartActivityClickAction
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.core.ui.widgetDueText
import cl.francisco.bitacora.core.ui.widgetLockedText
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.schedule.WidgetContent
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.navigation.DeepLinks
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

/**
 * Phase 10 is done when the widget shows the same three due items as Upcoming and hides the
 * Salud ones (SPEC §15). Today is 19-11-2026.
 */
@RunWith(AndroidJUnit4::class)
class UpcomingWidgetTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = d("19-11-2026")
    private lateinit var app: TestApp
    private lateinit var loader: WidgetContentLoader
    private var dentistId = 0L

    @Before
    fun setUp(): Unit = runBlocking {
        app = TestApp()
        loader = WidgetContentLoader(app.observeUpcoming, app.settings, app.time)
        val shower = app.newItem("Filtro de ducha")
        val filter = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = filter.id, date = d("10-05-2026"))) // due 10-11: overdue
        val dentist = app.newItem("Dentista", "Salud")
        dentistId = dentist.id
        app.newManualReminder(dentist, "Hora al dentista", today, dueTime = LocalTime.of(15, 30))
        app.newManualReminder(app.newItem("Auto", "Vehículos"), "Revisión técnica", d("01-12-2026"))
        app.newManualReminder(app.newItem("Extintor"), "Recarga", d("01-03-2027"))
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun `the widget takes the same first three as Upcoming`() = runBlocking {
        val upcoming = app.observeUpcoming.sections().first().flatMap { it.reminders }.take(3).map { it.reminder.id }
        val rows = (loader.load() as WidgetContent.Upcoming).rows
        assertEquals(upcoming, rows.map { it.reminderId })
    }

    @Test
    fun `it draws the rows, hides the Salud names and links each row to its item`() = runGlanceAppWidgetUnitTest {
        val content = runBlocking { loader.load() }
        setAppWidgetSize(DpSize(300.dp, 220.dp))
        setContext(context)
        provideComposable { WidgetBody(content, today) }

        onNode(hasText("Cambio de filtro")).assertExists()
        onNode(hasText("Filtro de ducha · vencido hace 9 días")).assertExists()
        onNode(hasText("Revisión técnica")).assertExists()
        onNode(hasText("Auto · en 12 días")).assertExists()
        // The dentist is in Salud: no name, no title.
        onNode(hasText("Recordatorio privado")).assertExists()
        onNode(hasText("hoy · 15:30")).assertExists()
        // hasText matches part of a text, so a name inside "Dentista · hoy" would be caught too.
        onNode(hasText("Filtro de ducha")).assertExists()
        onNode(hasText("Dentista")).assertDoesNotExist()
        onNode(hasText("Hora al dentista")).assertDoesNotExist()
        // Fourth by date: not in the widget.
        onNode(hasText("Recarga")).assertDoesNotExist()

        onNode(hasStartActivityClickAction(WidgetLinks.record(context))).assertExists()
        onNode(hasStartActivityClickAction(WidgetLinks.upcoming(context))).assertExists()
    }

    @Test
    fun `with nothing pending it says so`() = runGlanceAppWidgetUnitTest {
        setContext(context)
        provideComposable { WidgetBody(WidgetContent.Upcoming(emptyList()), today) }
        onNode(hasText("Nada pendiente")).assertExists()
    }

    @Test
    fun `with the lock on it only shows counts`() = runGlanceAppWidgetUnitTest {
        val locked = runBlocking {
            app.settings.update { it.copy(biometricLock = true) }
            loader.load()
        }
        setContext(context)
        provideComposable { WidgetBody(locked, today) }
        onNode(hasText("1 vencido · 1 para hoy")).assertExists()
        onNode(hasText("Cambio de filtro")).assertDoesNotExist()
    }

    @Test
    fun `texts of the dates and the counts`() {
        val resources = context.resources
        assertEquals("vencido hace 3 días", resources.widgetDueText(d("16-11-2026"), null, today))
        assertEquals("hoy · 15:30", resources.widgetDueText(today, LocalTime.of(15, 30), today))
        assertEquals("mañana · 09:00", resources.widgetDueText(d("20-11-2026"), LocalTime.of(9, 0), today))
        assertEquals("en 12 días", resources.widgetDueText(d("01-12-2026"), LocalTime.of(9, 0), today))
        assertEquals("Nada vencido ni para hoy", resources.widgetLockedText(0, 0))
        assertEquals("2 vencidos", resources.widgetLockedText(2, 0))
        assertEquals("3 para hoy", resources.widgetLockedText(0, 3))
    }

    @Test
    fun `rows open their item in a new task, like the notifications`() {
        val intent = WidgetLinks.item(context, dentistId)
        assertEquals(DeepLinks.item(dentistId), intent.data)
        assertEquals("cl.francisco.bitacora.MainActivity", intent.component?.className)
        assertEquals(DeepLinks.pickItem(), WidgetLinks.record(context).data)
    }
}
