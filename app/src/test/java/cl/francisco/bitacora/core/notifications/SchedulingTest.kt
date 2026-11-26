package cl.francisco.bitacora.core.notifications

import android.app.AlarmManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.reminders.TimedNoticeCalculator
import cl.francisco.bitacora.testutil.FakeDailyCheckScheduler
import cl.francisco.bitacora.testutil.FakeWidgetUpdates
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.time.LocalTime

/** Exact alarms (SPEC §8, "Alarmas exactas") and the daily worker. */
@RunWith(AndroidJUnit4::class)
class SchedulingTest {

    private lateinit var app: TestApp
    private lateinit var shower: Item
    private lateinit var scheduler: TimedReminderScheduler
    private lateinit var alarmManager: AlarmManager
    private val today = d("19-11-2026")

    @Before
    fun setUp() = runTest {
        app = TestApp()
        shower = app.newItem("Filtro de ducha")
        scheduler = TimedReminderScheduler(app.context, app.timedReminders)
        alarmManager = app.context.getSystemService(AlarmManager::class.java)
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun `an alarm is set at the notice time and cancelled when it no longer applies`() = runTest {
        val reminder = app.newManualReminder(shower, "Técnico", today, dueTime = LocalTime.of(15, 30), advanceMinutes = 60)
        app.time.setNow(today, LocalTime.of(10, 0))

        scheduler.reschedule(reminder.id)

        val alarm = requireNotNull(shadowOf(alarmManager).peekNextScheduledAlarm())
        assertEquals(TimedNoticeCalculator.noticeAt(reminder, app.time.zone())?.toEpochMilli(), alarm.triggerAtMs)

        app.reminders.update(reminder.copy(timedNotifiedAt = app.time.now()))
        scheduler.reschedule(reminder.id)
        assertNull(shadowOf(alarmManager).peekNextScheduledAlarm())
    }

    @Test
    fun `rescheduling after the notice time but before the appointment notifies at once`() = runTest {
        val reminder = app.newManualReminder(shower, "Técnico", today, dueTime = LocalTime.of(15, 30), advanceMinutes = 60)
        app.time.setNow(today, LocalTime.of(15, 0))

        scheduler.rescheduleAll()

        assertEquals(reminder.id, app.publisher.timedNotices.single().first.reminder.id)
        assertNull(shadowOf(alarmManager).peekNextScheduledAlarm())
    }

    @Test
    fun `the daily worker checks and schedules the next day, a manual run does not`() = runTest {
        val daily = FakeDailyCheckScheduler()
        val widgets = FakeWidgetUpdates()
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                DailyReminderWorker(appContext, workerParameters, app.runDailyCheck, daily, widgets)
        }

        val worker = TestListenableWorkerBuilder<DailyReminderWorker>(app.context).setWorkerFactory(factory).build()
        assertTrue(worker.doWork() is ListenableWorker.Result.Success)
        assertEquals(listOf(true), daily.ensured)
        // The widget follows each daily check (section 9).
        assertEquals(1, widgets.refreshes)

        val manual = TestListenableWorkerBuilder<DailyReminderWorker>(app.context)
            .setWorkerFactory(factory)
            .setInputData(workDataOf(DailyReminderWorker.KEY_IGNORE_WINDOW to true))
            .build()
        manual.doWork()
        assertEquals(listOf(true), daily.ensured)
    }
}
