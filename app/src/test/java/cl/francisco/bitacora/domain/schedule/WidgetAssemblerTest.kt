package cl.francisco.bitacora.domain.schedule

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId

/** Section 9, "Widget de inicio". Today is 19-11-2026. */
class WidgetAssemblerTest {

    private val today = d("19-11-2026")
    private val home = Category(id = 1, name = "Hogar", emoji = "🏠")
    private val health = Category(id = 2, name = "Salud", emoji = "🩺", isSensitive = true)

    private fun upcoming(id: Long, name: String, date: String?, category: Category = home, time: LocalTime? = null): UpcomingReminder {
        val item = Item(id = id, categoryId = category.id, name = name)
        val reminder = Reminder(
            id = id,
            itemId = id,
            source = ReminderSource.MANUAL,
            title = "Recordatorio $id",
            dueDate = date?.let(::d),
            dueTime = time,
            advanceDays = 7,
        )
        return UpcomingAssembler.build(today, reminder, item, category, null, emptyList())
    }

    private val list = UpcomingAssembler.sorted(
        listOf(
            upcoming(1, "Filtro de ducha", "10-11-2026"),
            upcoming(2, "Dentista", "19-11-2026", health, LocalTime.of(15, 30)),
            upcoming(3, "Auto", "01-12-2026"),
            upcoming(4, "Extintor", "01-03-2027"),
            upcoming(5, "Bicicleta", null),
        ),
    )

    @Test
    fun `the first three with a date, overdue first, as in Upcoming`() {
        val rows = (WidgetAssembler.build(list, today, locked = false) as WidgetContent.Upcoming).rows
        assertEquals(listOf(1L, 2L, 3L), rows.map { it.reminderId })
        assertEquals(ReminderStatus.OVERDUE, rows[0].status)
        assertEquals("Filtro de ducha", rows[0].itemName)
        assertEquals("Recordatorio 1", rows[0].title)
        assertEquals(LocalTime.of(15, 30), rows[1].time)
    }

    @Test
    fun `sensitive categories show no names`() {
        val dentist = (WidgetAssembler.build(list, today, locked = false) as WidgetContent.Upcoming).rows[1]
        assertTrue(dentist.isPrivate)
        assertNull(dentist.itemName)
        assertNull(dentist.title)
        assertNull(dentist.emoji)
        // It still opens its item.
        assertEquals(2L, dentist.itemId)
    }

    @Test
    fun `without dated reminders there is nothing pending`() {
        val content = WidgetAssembler.build(listOf(upcoming(5, "Bicicleta", null)), today, locked = false)
        assertEquals(WidgetContent.Upcoming(emptyList()), content)
    }

    @Test
    fun `with the lock on it only counts overdue and due today`() {
        assertEquals(WidgetContent.Locked(overdue = 1, dueToday = 1), WidgetAssembler.build(list, today, locked = true))
    }

    @Test
    fun `the refresh comes a minute after the next midnight, also across a daylight saving change`() {
        val zone = ZoneId.of("America/Santiago")
        val evening = d("19-11-2026").atTime(22, 0).atZone(zone).toInstant()
        assertEquals(Duration.ofHours(2).plusMinutes(1), WidgetAssembler.delayUntilNextRefresh(evening, zone))

        // 06-09-2026 00:00 does not exist in Santiago: the clock jumps to 01:00.
        val beforeGap = d("05-09-2026").atTime(23, 0).atZone(zone).toInstant()
        val delay = WidgetAssembler.delayUntilNextRefresh(beforeGap, zone)
        assertFalse(delay.isNegative)
        assertEquals(LocalTime.of(1, 1), beforeGap.plus(delay).atZone(zone).toLocalTime())
    }
}
