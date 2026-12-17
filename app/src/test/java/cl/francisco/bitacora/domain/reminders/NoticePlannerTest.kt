package cl.francisco.bitacora.domain.reminders

import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.schedule.EffectiveDue
import cl.francisco.bitacora.domain.schedule.ReminderStatus
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * SPEC §14 table: due on 10-12-2026, 7 days of advance notice and overdue notices every 7 days
 * (unless stated otherwise).
 */
class NoticePlannerTest {

    private val due = d("10-12-2026")

    private fun plan(
        today: String,
        lastNotified: String? = null,
        snoozedUntil: String? = null,
        repeatDays: Int = 7,
        advanceDays: Int = 7,
        state: ReminderState = ReminderState.PENDING,
        source: ReminderSource = ReminderSource.AUTO,
        archived: Boolean = false,
        effectiveDate: LocalDate? = due,
        repeatOverdue: Boolean = true,
    ): NoticeType? {
        val reminder = Reminder(
            id = 1,
            itemId = 1,
            taskId = 1,
            source = source,
            title = if (source == ReminderSource.MANUAL) "Control" else null,
            dueDate = due,
            advanceDays = advanceDays,
            state = state,
            lastNotifiedOn = lastNotified?.let(::d),
            snoozedUntil = snoozedUntil?.let(::d),
        )
        val upcoming = UpcomingReminder(
            reminder = reminder,
            item = Item(id = 1, categoryId = 1, name = "Auto", archived = archived),
            category = Category(id = 1, name = "Vehículos", emoji = "🚗"),
            task = Task(id = 1, itemId = 1, name = "Cambio de aceite", advanceDays = advanceDays, repeatOverdue = repeatOverdue),
            due = EffectiveDue(date = effectiveDate),
            status = ReminderStatus.of(effectiveDate, d(today), advanceDays),
        )
        val notices = NoticePlanner.plan(d(today), listOf(upcoming), AppSettings(overdueRepeatDays = repeatDays))
        assertTrue(notices.size <= 1)
        return notices.singleOrNull()?.type
    }

    @Test
    fun `a task that should not notify again stops after the overdue notice`() {
        // Phase 12, "Si se me pasa: no volver a avisar": the notice when it becomes overdue still comes.
        assertEquals(NoticeType.OVERDUE, plan("13-12-2026", lastNotified = "03-12-2026", repeatOverdue = false))
        assertNull(plan("17-12-2026", lastNotified = "10-12-2026", repeatOverdue = false))
        assertNull(plan("30-12-2026", lastNotified = "10-12-2026", repeatOverdue = false))
    }

    @Test
    fun `manual reminders of that task keep the repetition from Settings`() = assertEquals(
        NoticeType.OVERDUE,
        plan("17-12-2026", lastNotified = "10-12-2026", source = ReminderSource.MANUAL, repeatOverdue = false),
    )

    @Test
    fun `02-12 without notices - nothing yet`() = assertNull(plan("02-12-2026"))

    @Test
    fun `03-12 without notices - advance notice`() =
        assertEquals(NoticeType.ADVANCE, plan("03-12-2026"))

    @Test
    fun `05-12 after the advance notice - nothing`() = assertNull(plan("05-12-2026", lastNotified = "03-12-2026"))

    @Test
    fun `10-12 after the advance notice - due today`() =
        assertEquals(NoticeType.DUE_TODAY, plan("10-12-2026", lastNotified = "03-12-2026"))

    @Test
    fun `13-12 with the phone off since 02-12 - a single overdue notice`() =
        assertEquals(NoticeType.OVERDUE, plan("13-12-2026"))

    @Test
    fun `16-12 six days after the last notice - nothing`() =
        assertNull(plan("16-12-2026", lastNotified = "10-12-2026"))

    @Test
    fun `17-12 seven days after the last notice - overdue`() =
        assertEquals(NoticeType.OVERDUE, plan("17-12-2026", lastNotified = "10-12-2026"))

    @Test
    fun `17-12 without repetition - nothing`() =
        assertNull(plan("17-12-2026", lastNotified = "10-12-2026", repeatDays = 0))

    @Test
    fun `12-12 snoozed until 17-12 - nothing`() =
        assertNull(plan("12-12-2026", lastNotified = "10-12-2026", snoozedUntil = "17-12-2026"))

    @Test
    fun `17-12 when the snooze ends - overdue`() =
        assertEquals(NoticeType.OVERDUE, plan("17-12-2026", lastNotified = "10-12-2026", snoozedUntil = "17-12-2026"))

    @Test
    fun `04-12 when a snooze of the advance notice ends - advance notice`() =
        assertEquals(NoticeType.ADVANCE, plan("04-12-2026", lastNotified = "03-12-2026", snoozedUntil = "04-12-2026"))

    @Test
    fun `after the notice at the end of a snooze, the next day is quiet`() =
        assertNull(plan("18-12-2026", lastNotified = "17-12-2026", snoozedUntil = "17-12-2026"))

    @Test
    fun `overdue notices keep repeating every r days`() {
        assertNull(plan("23-12-2026", lastNotified = "17-12-2026"))
        assertEquals(NoticeType.OVERDUE, plan("24-12-2026", lastNotified = "17-12-2026"))
    }

    @Test
    fun `without advance days there is no advance notice`() {
        assertNull(plan("09-12-2026", advanceDays = 0))
        assertEquals(NoticeType.DUE_TODAY, plan("10-12-2026", advanceDays = 0))
    }

    @Test
    fun `archived items never notify`() = assertNull(plan("10-12-2026", archived = true))

    @Test
    fun `done manual reminders never notify`() =
        assertNull(plan("10-12-2026", source = ReminderSource.MANUAL, state = ReminderState.DONE))

    @Test
    fun `pending manual reminders notify like automatic ones`() =
        assertEquals(NoticeType.DUE_TODAY, plan("10-12-2026", source = ReminderSource.MANUAL))

    @Test
    fun `an unknown effective date never notifies`() =
        assertNull(plan("10-12-2026", effectiveDate = null))
}
