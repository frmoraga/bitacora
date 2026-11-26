package cl.francisco.bitacora.domain.model

import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** What makes a backup restorable (SPEC §11) and when Upcoming asks for one (RF-29). */
class BackupTest {

    private val home = Category(id = 1, name = "Hogar", emoji = "🏠")
    private val shower = Item(id = 1, categoryId = 1, name = "Filtro de ducha")
    private val change = Task(id = 1, itemId = 1, name = "Cambio de filtro", advanceDays = 7)
    private val entry = Entry(id = 1, itemId = 1, taskId = 1, date = d("10-05-2026"))
    private val valid = BackupSnapshot(
        categories = listOf(home),
        items = listOf(shower),
        tasks = listOf(change),
        entries = listOf(entry),
        readings = emptyList(),
        reminders = listOf(
            Reminder(id = 1, itemId = 1, taskId = 1, source = ReminderSource.AUTO, dueDate = d("10-11-2026"), baseEntryId = 1, advanceDays = 7),
        ),
        attachments = listOf(Attachment(id = 1, entryId = 1, fileName = "a.jpg", displayName = "Boleta.jpg", mimeType = Attachment.MIME_JPEG, sizeBytes = 1)),
    )

    @Test
    fun `a consistent snapshot can be restored, an empty one too`() {
        assertNull(valid.problem())
        assertNull(BackupSnapshot().problem())
    }

    @Test
    fun `broken references, repeated ids or names and paths are refused`() {
        assertEquals("item 1: unknown category", valid.copy(categories = emptyList()).problem())
        assertEquals("entry 1: unknown task", valid.copy(entries = listOf(entry.copy(taskId = 9))).problem())
        assertEquals("items: repeated id", valid.copy(items = listOf(shower, shower.copy(name = "Otro"))).problem())
        assertEquals("categories: repeated name", valid.copy(categories = listOf(home, home.copy(id = 2, name = "HOGAR"))).problem())
        assertEquals(
            "tasks: repeated name",
            valid.copy(tasks = listOf(change, change.copy(id = 2, name = "cambio de FILTRO"))).problem(),
        )
        val outside = valid.attachments.single().copy(fileName = "../datos.db")
        assertEquals("attachment 1: file name", valid.copy(attachments = listOf(outside)).problem())
        val manual = Reminder(id = 2, itemId = 1, source = ReminderSource.MANUAL, title = null, dueDate = d("01-12-2026"), advanceDays = 1)
        assertEquals("reminder 2: manual without title or date", valid.copy(reminders = valid.reminders + manual).problem())
        val reading = MeterReading(id = 1, itemId = 1, entryId = 7, date = d("10-05-2026"), value = 10)
        assertEquals("reading 1: unknown entry", valid.copy(readings = listOf(reading)).problem())
    }

    @Test
    fun `plain file names only`() {
        assertTrue(BackupSnapshot.isPlainFileName("7c1e.jpg"))
        listOf("", "..", ".", "a/b.jpg", "a\\b.jpg", "/x.jpg").forEach { assertFalse(it, BackupSnapshot.isPlainFileName(it)) }
    }

    @Test
    fun `Upcoming asks for an export after 30 days, counting from the first item when there is no backup`() {
        val zone = ZoneId.of("America/Santiago")
        val today = d("19-11-2026")
        fun at(date: String): Instant = d(date).atTime(12, 0).atZone(zone).toInstant()

        assertFalse(BackupReminder.isDue(lastBackupAt = null, firstItemAt = null, today = today, zone = zone))
        assertFalse(BackupReminder.isDue(null, at("01-11-2026"), today, zone))
        assertTrue(BackupReminder.isDue(null, at("19-10-2026"), today, zone))
        assertFalse(BackupReminder.isDue(at("20-10-2026"), at("01-01-2026"), today, zone))
        assertTrue(BackupReminder.isDue(at("19-10-2026"), at("01-01-2026"), today, zone))
    }
}
