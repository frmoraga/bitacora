package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.NoticeType
import cl.francisco.bitacora.domain.reminders.TimedNoticeCalculator
import cl.francisco.bitacora.domain.reminders.TimedNoticeDecision
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

/** The daily check (SPEC §8), timed notices (§5.11) and who tells the notifications about changes. */
@RunWith(AndroidJUnit4::class)
class NoticeUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var shower: Item
    private val today = d("19-11-2026")

    @Before
    fun setUp() = runTest {
        app = TestApp()
        shower = app.newItem("Filtro de ducha")
    }

    @After
    fun tearDown() = app.close()

    /** "Cambio de filtro" every 6 months, last done 10-05-2026: overdue since 10-11-2026. */
    private suspend fun overdueFilter(): Long {
        val task = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = task.id, date = d("10-05-2026")))
        return requireNotNull(app.autoReminder(task)).id
    }

    @Test
    fun `nothing is posted before the notice time or after 22 00`() = runTest {
        overdueFilter()
        app.time.setNow(today, LocalTime.of(8, 59))
        assertEquals(DailyCheckResult.OutsideWindow, app.runDailyCheck())
        app.time.setNow(today, LocalTime.of(22, 30))
        assertEquals(DailyCheckResult.OutsideWindow, app.runDailyCheck())
        assertTrue(app.publisher.dayNotices.isEmpty())
    }

    @Test
    fun `posts once and marks the day`() = runTest {
        val id = overdueFilter()
        app.newManualReminder(shower, "Revisar presión", d("01-03-2027"))
        app.time.setNow(today, LocalTime.of(9, 5))

        assertEquals(DailyCheckResult.Posted(1), app.runDailyCheck())
        val notice = app.publisher.dayNotices.single()
        assertEquals(id, notice.upcoming.reminder.id)
        assertEquals(NoticeType.OVERDUE, notice.type)
        assertEquals(today, app.reminders.get(id)?.lastNotifiedOn)

        // A second run the same day posts nothing.
        assertEquals(DailyCheckResult.Posted(0), app.runDailyCheck())
    }

    @Test
    fun `blocked notifications post and mark nothing, so they come back later`() = runTest {
        val id = overdueFilter()
        app.publisher.allowed = false
        app.time.setNow(today, LocalTime.of(9, 5))

        assertEquals(DailyCheckResult.NotificationsBlocked, app.runDailyCheck())
        assertNull(app.reminders.get(id)?.lastNotifiedOn)
    }

    @Test
    fun `the debug check ignores the time window`() = runTest {
        overdueFilter()
        app.time.setNow(today, LocalTime.of(7, 0))
        assertEquals(DailyCheckResult.Posted(1), app.runDailyCheck(ignoreWindow = true))
    }

    @Test
    fun `archived items are not notified`() = runTest {
        overdueFilter()
        app.setItemArchived(shower.id, archived = true)
        app.time.setNow(today, LocalTime.of(9, 5))
        assertEquals(DailyCheckResult.Posted(0), app.runDailyCheck())
    }

    @Test
    fun `the exact notice goes out once at its time`() = runTest {
        val reminder = app.newManualReminder(shower, "Técnico", today, dueTime = LocalTime.of(15, 30), advanceMinutes = 60)
        val noticeAt = requireNotNull(TimedNoticeCalculator.noticeAt(reminder, app.time.zone()))

        app.time.setNow(today, LocalTime.of(12, 0))
        assertEquals(TimedNoticeDecision.ScheduleAt(noticeAt), app.timedReminders.decision(reminder.id))
        assertFalse(app.timedReminders.deliver(reminder.id, noticeAt))

        app.time.setNow(today, LocalTime.of(14, 30))
        assertTrue(app.timedReminders.deliver(reminder.id, noticeAt))
        assertEquals(reminder.id, app.publisher.timedNotices.single().first.reminder.id)
        assertNotNull(app.reminders.get(reminder.id)?.timedNotifiedAt)

        assertFalse(app.timedReminders.deliver(reminder.id, noticeAt))
        assertEquals(TimedNoticeDecision.Cancel, app.timedReminders.decision(reminder.id))
    }

    @Test
    fun `a stale alarm does nothing after the reminder moved`() = runTest {
        val reminder = app.newManualReminder(shower, "Técnico", today, dueTime = LocalTime.of(15, 30))
        val oldNoticeAt = requireNotNull(TimedNoticeCalculator.noticeAt(reminder, app.time.zone()))
        app.saveManualReminder(
            ManualReminderDraft(
                reminderId = reminder.id,
                itemId = shower.id,
                title = "Técnico",
                dueDate = today,
                dueTime = LocalTime.of(17, 0),
                advanceDays = 1,
            ),
        )
        app.time.setNow(today, LocalTime.of(14, 30))
        assertFalse(app.timedReminders.deliver(reminder.id, oldNoticeAt))
        assertTrue(app.publisher.timedNotices.isEmpty())
    }

    @Test
    fun `after the notice time but before the appointment it notifies at once, after it never`() = runTest {
        val reminder = app.newManualReminder(shower, "Técnico", today, dueTime = LocalTime.of(15, 30))
        app.time.setNow(today, LocalTime.of(15, 0))
        assertEquals(TimedNoticeDecision.NotifyNow, app.timedReminders.decision(reminder.id))
        app.time.setNow(today, LocalTime.of(16, 0))
        assertEquals(TimedNoticeDecision.Cancel, app.timedReminders.decision(reminder.id))
        assertFalse(app.timedReminders.deliver(reminder.id, expectedNoticeAt = null))
    }

    @Test
    fun `every change to reminders is reported to the notifications`() = runTest {
        val autoId = overdueFilter()
        assertTrue(autoId in app.changes.all)

        val manual = app.newManualReminder(shower, "Revisar presión", d("25-11-2026"))
        app.changes.batches.clear()
        app.snoozeReminder(autoId, SnoozeOption.ONE_WEEK)
        app.completeReminder(manual.id)
        assertEquals(listOf(setOf(autoId), setOf(manual.id)), app.changes.batches)

        val other = app.newManualReminder(shower, "Otro", d("01-12-2026"))
        app.changes.batches.clear()
        app.setItemArchived(shower.id, archived = true)
        assertEquals(setOf(autoId, other.id), app.changes.batches.single())

        app.changes.batches.clear()
        app.deleteItem(shower.id)
        assertEquals(setOf(autoId, other.id), app.changes.batches.single())
    }

    @Test
    fun `switching reminders off reports the removed reminder`() = runTest {
        val autoId = overdueFilter()
        val task = requireNotNull(app.reminders.get(autoId)?.taskId)
        app.changes.batches.clear()
        app.setTaskReminders(task, enabled = false)
        assertEquals(setOf(autoId), app.changes.batches.single())
    }
}
