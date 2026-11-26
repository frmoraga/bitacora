package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class UpcomingAssemblerTest {

    private val today = d("19-11-2026")

    @Test
    fun `groups by days left`() {
        fun group(date: String?) = UpcomingAssembler.groupOf(today, date?.let(::d))
        assertEquals(UpcomingGroup.OVERDUE, group("18-11-2026"))
        assertEquals(UpcomingGroup.TODAY, group("19-11-2026"))
        assertEquals(UpcomingGroup.NEXT_7_DAYS, group("20-11-2026"))
        assertEquals(UpcomingGroup.NEXT_7_DAYS, group("26-11-2026"))
        assertEquals(UpcomingGroup.NEXT_30_DAYS, group("27-11-2026"))
        assertEquals(UpcomingGroup.NEXT_30_DAYS, group("19-12-2026"))
        assertEquals(UpcomingGroup.LATER, group("20-12-2026"))
        assertEquals(UpcomingGroup.NO_ESTIMATE, group(null))
    }

    @Test
    fun `leaves out done reminders and archived items, sorts by effective date`() {
        val category = Category(id = 1, name = "Salud", emoji = "🩺", isSensitive = true)
        val dentist = Item(id = 1, categoryId = 1, name = "Dentista", emoji = "🦷")
        val doctor = Item(id = 2, categoryId = 1, name = "Médico general")
        val archived = Item(id = 3, categoryId = 1, name = "Kinesiólogo", archived = true)
        val control = Task(id = 10, itemId = 1, name = "Control", advanceDays = 14)

        fun manual(id: Long, item: Item, date: String, time: LocalTime? = null, state: ReminderState = ReminderState.PENDING) =
            Reminder(
                id = id,
                itemId = item.id,
                source = ReminderSource.MANUAL,
                title = "Recordatorio $id",
                dueDate = d(date),
                dueTime = time,
                advanceDays = 1,
                state = state,
            )

        val auto = Reminder(id = 5, itemId = 1, taskId = 10, source = ReminderSource.AUTO, dueDate = d("10-12-2026"), advanceDays = 14)
        val reminders = listOf(
            manual(1, doctor, "05-12-2026", LocalTime.of(15, 30)),
            manual(2, doctor, "05-12-2026"),
            manual(3, archived, "01-12-2026"),
            manual(4, dentist, "01-12-2026", state = ReminderState.DONE),
            auto,
            manual(6, dentist, "18-11-2026"),
        )

        val upcoming = UpcomingAssembler.assemble(
            today = today,
            reminders = reminders,
            items = listOf(dentist, doctor, archived),
            categories = listOf(category),
            tasks = listOf(control),
            readings = emptyList(),
        )

        // Untimed before timed on the same day.
        assertEquals(listOf(6L, 2L, 1L, 5L), upcoming.map { it.reminder.id })
        assertEquals("Control", upcoming.last().title)
        assertEquals("🦷", upcoming.last().emoji)
        assertEquals("🩺", upcoming[1].emoji)
        assertEquals(ReminderStatus.OVERDUE, upcoming.first().status)
        // 21 days left with 14 days of advance notice.
        assertEquals(ReminderStatus.UP_TO_DATE, upcoming.last().status)

        val sections = UpcomingAssembler.group(today, upcoming)
        assertEquals(listOf(UpcomingGroup.OVERDUE, UpcomingGroup.NEXT_30_DAYS), sections.map { it.group })
        assertEquals(listOf(2L, 1L, 5L), sections[1].reminders.map { it.reminder.id })
    }
}
