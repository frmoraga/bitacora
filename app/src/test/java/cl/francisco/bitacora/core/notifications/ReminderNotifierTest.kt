package cl.francisco.bitacora.core.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.reminders.NoticeType
import cl.francisco.bitacora.domain.reminders.PlannedNotice
import cl.francisco.bitacora.domain.schedule.EffectiveDue
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.testutil.FakeTimeProvider
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalTime

/** Notification texts and shape of SPEC §8 ("Contenido" and "Acciones"). */
@RunWith(AndroidJUnit4::class)
class ReminderNotifierTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val time = FakeTimeProvider()
    private val today = d("19-11-2026")
    private val notifier = ReminderNotifier(context, time)
    private val manager = context.getSystemService(NotificationManager::class.java)

    private val vehicles = Category(id = 2, name = "Vehículos", emoji = "🚗")
    private val health = Category(id = 3, name = "Salud", emoji = "🩺", isSensitive = true)
    private val car = Item(id = 10, categoryId = 2, name = "Auto")
    private val dentist = Item(id = 11, categoryId = 3, name = "Dentista", emoji = "🦷")
    private val oil = Task(id = 20, itemId = 10, name = "Cambio de aceite", advanceDays = 14)

    private fun auto(id: Long, date: LocalDate) = UpcomingReminder(
        reminder = Reminder(id = id, itemId = car.id, taskId = oil.id, source = ReminderSource.AUTO, dueDate = date, advanceDays = 14),
        item = car,
        category = vehicles,
        task = oil,
        due = EffectiveDue(date = date),
        status = ReminderStatus.SOON,
    )

    private fun appointment(id: Long, date: LocalDate, time: LocalTime?) = UpcomingReminder(
        reminder = Reminder(
            id = id,
            itemId = dentist.id,
            source = ReminderSource.MANUAL,
            title = "Hora al dentista",
            dueDate = date,
            dueTime = time,
            advanceMinutes = time?.let { 120 },
            advanceDays = 1,
        ),
        item = dentist,
        category = health,
        task = null,
        due = EffectiveDue(date = date),
        status = ReminderStatus.SOON,
    )

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ReminderNotifier.createChannel(context)
    }

    private fun posted(id: Long): Notification = requireNotNull(shadowOf(manager).getNotification(id.toInt()))

    private val Notification.title get() = extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString()
    private val Notification.text get() = extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()

    @Test
    fun `texts of the spec table`() {
        val resources = context.resources
        assertEquals("🚗 Auto: Cambio de aceite", resources.noticeTitle(auto(1, d("10-01-2027"))))
        assertEquals(
            "Vence el 10-01-2027, en 14 días",
            resources.dayNoticeText(auto(1, d("10-01-2027")), NoticeType.ADVANCE, d("27-12-2026")),
        )
        assertEquals("Vence hoy", resources.dayNoticeText(auto(1, today), NoticeType.DUE_TODAY, today))
        assertEquals("Vencido hace 12 días", resources.dayNoticeText(auto(1, d("07-11-2026")), NoticeType.OVERDUE, today))
        assertEquals(
            "Mañana a las 15:30",
            resources.dayNoticeText(appointment(2, d("05-12-2026"), LocalTime.of(15, 30)), NoticeType.ADVANCE, d("04-12-2026")),
        )
        assertEquals(
            "Hoy a las 15:30",
            resources.dayNoticeText(appointment(2, d("05-12-2026"), LocalTime.of(15, 30)), NoticeType.DUE_TODAY, d("05-12-2026")),
        )
        assertEquals(
            "El 05-12-2026 a las 15:30, en 3 días",
            resources.dayNoticeText(appointment(2, d("05-12-2026"), LocalTime.of(15, 30)), NoticeType.ADVANCE, d("02-12-2026")),
        )
    }

    @Test
    fun `exact notice says how long is left`() {
        val resources = context.resources
        val appointment = appointment(2, d("05-12-2026"), LocalTime.of(15, 30))
        fun at(hour: Int, minute: Int) = d("05-12-2026").atTime(hour, minute).atZone(time.zone()).toInstant()
        assertEquals("En 2 horas, a las 15:30", resources.timedNoticeText(appointment, at(13, 30), time.zone()))
        assertEquals("En 1 hora, a las 15:30", resources.timedNoticeText(appointment, at(14, 30), time.zone()))
        assertEquals("En 15 minutos, a las 15:30", resources.timedNoticeText(appointment, at(15, 15), time.zone()))
        assertEquals("Ahora, a las 15:30", resources.timedNoticeText(appointment, at(15, 30), time.zone()))
    }

    @Test
    fun `day notices carry record and snooze, open the item and group with a summary`() {
        notifier.publishDayNotices(
            listOf(
                PlannedNotice(auto(1, d("07-11-2026")), NoticeType.OVERDUE),
                PlannedNotice(appointment(2, d("20-11-2026"), null), NoticeType.ADVANCE),
            ),
            today,
        )

        val oilNotice = posted(1)
        assertEquals("🚗 Auto: Cambio de aceite", oilNotice.title)
        assertEquals("Vencido hace 12 días", oilNotice.text)
        assertEquals(listOf("Registrar", "Posponer 1 semana"), oilNotice.actions.map { it.title.toString() })
        assertEquals(ReminderNotifier.GROUP, oilNotice.group)
        assertEquals("bitacora://item/10", shadowOf(oilNotice.contentIntent).savedIntent.data.toString())
        assertEquals(
            "bitacora://entry/new?itemId=10&taskId=20",
            shadowOf(oilNotice.actions[0].actionIntent).savedIntent.data.toString(),
        )

        val summary = requireNotNull(shadowOf(manager).getNotification(ReminderNotifier.SUMMARY_ID))
        assertEquals("2 recordatorios", summary.title)
        assertEquals(3, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun `sensitive categories hide the details on the lock screen`() {
        notifier.publishDayNotices(listOf(PlannedNotice(appointment(2, d("20-11-2026"), null), NoticeType.ADVANCE)), today)
        val notice = posted(2)
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, notice.visibility)
        assertEquals("Tienes un recordatorio", notice.publicVersion.text)

        notifier.publishDayNotices(listOf(PlannedNotice(auto(1, today), NoticeType.DUE_TODAY)), today)
        assertNull(posted(1).publicVersion)
    }

    @Test
    fun `the exact notice has record but not snooze`() {
        val appointment = appointment(2, d("05-12-2026"), LocalTime.of(15, 30))
        notifier.publishTimedNotice(appointment, d("05-12-2026").atTime(13, 30).atZone(time.zone()).toInstant())
        val notice = posted(2)
        assertEquals("🦷 Dentista: Hora al dentista", notice.title)
        assertEquals("En 2 horas, a las 15:30", notice.text)
        assertEquals(listOf("Registrar"), notice.actions.map { it.title.toString() })
    }

    @Test
    fun `cancel removes the notice and the test notification is sent`() {
        notifier.publishDayNotices(listOf(PlannedNotice(auto(1, today), NoticeType.DUE_TODAY)), today)
        notifier.cancel(1)
        assertNull(shadowOf(manager).getNotification(1))

        assertTrue(notifier.publishTest())
        assertEquals("Notificación de prueba", requireNotNull(shadowOf(manager).getNotification(ReminderNotifier.TEST_ID)).title)
    }

    @Test
    fun `without permission nothing is posted`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(notifier.canPublish())
        notifier.publishDayNotices(listOf(PlannedNotice(auto(1, today), NoticeType.DUE_TODAY)), today)
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }
}
