package cl.francisco.bitacora.core.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.MeterReadingDraft
import cl.francisco.bitacora.domain.usecase.SnoozeOption
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * SPEC §14, "Respaldo": exporting and importing into an empty database leaves the same data and
 * files; a zip with ".." is refused; a future formatVersion is refused.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {

    private lateinit var source: TestApp
    private lateinit var target: TestApp

    @Before
    fun setUp() {
        source = TestApp()
        target = TestApp()
    }

    @After
    fun tearDown() {
        listOf(source.storage.directory, source.storage.pendingDirectory).forEach { it.deleteRecursively() }
        source.close()
        target.close()
    }

    /** A car with km, an oil change with a receipt photo, a manual reminder with a time, a snoozed one. */
    private suspend fun seed() = with(source) {
        val car = newItem("Auto", "Vehículos", meterUnit = "km")
        val oil = newTask(car, "Cambio de aceite", Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000), advanceDays = 14)
        // "Si se me pasa: no volver a avisar" travels in the backup too.
        tasks.update(oil.copy(repeatOverdue = false))
        saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-01-2026"), value = 40_000))
        storage.pendingFile("boleta.jpg").apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(1, 2, 3))
        storage.commit(listOf("boleta.jpg"))
        saveEntry(
            EntryDraft(
                itemId = car.id,
                taskId = oil.id,
                date = d("10-07-2026"),
                description = "Aceite 5W-30",
                place = "Lubricentro",
                costClp = 42_990,
                meterValue = 45_400,
                newAttachments = listOf(PendingAttachment("boleta.jpg", "Boleta.jpg", Attachment.MIME_JPEG, 3)),
            ),
        )
        val dentist = newItem("Dentista", "Salud")
        newManualReminder(dentist, "Hora al dentista", d("05-12-2026"), dueTime = LocalTime.of(15, 30))
        val physio = newManualReminder(newItem("Kinesiólogo", "Salud"), "Sesión", d("10-11-2026"))
        snoozeReminder(physio.id, SnoozeOption.ONE_WEEK)
    }

    private suspend fun exported(): ByteArray {
        val bytes = ByteArrayOutputStream()
        assertTrue(source.backupExporter.export(bytes) is ExportResult.Exported)
        return bytes.toByteArray()
    }

    private fun entries(zip: ByteArray): List<String> = ZipInputStream(ByteArrayInputStream(zip)).use { input ->
        generateSequence { input.nextEntry }.map { it.name }.toList()
    }

    @Test
    fun `export and import into an empty database leave the same data and files`() = runTest {
        seed()
        val before = source.readBackupSnapshot()
        val zip = exported()
        assertEquals(listOf("manifest.json", "data.json", "attachments/boleta.jpg"), entries(zip))
        assertNotNull(source.settings.current().lastBackupAt)

        // A new phone: the attachments folder is empty.
        source.storage.directory.deleteRecursively()
        val check = target.backupImporter.check { ByteArrayInputStream(zip) }
        assertEquals(3, (check as BackupCheck.Ready).summary.items)
        assertEquals(1, check.summary.entries)
        assertEquals(1, check.summary.attachments)

        val result = target.backupImporter.restore { ByteArrayInputStream(zip) }

        assertTrue(result is ImportBackupResult.Restored)
        assertEquals(before, target.readBackupSnapshot())
        assertTrue(target.storage.file("boleta.jpg").readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        // Notices and alarms of every pending reminder refresh, and the daily check is kept.
        assertEquals(before.reminders.filter { it.isPending }.map { it.id }.toSet(), target.changes.batches.single())
        assertEquals(listOf(false), target.dailyCheck.ensured)
        assertFalse(File(target.context.cacheDir, "import").exists())
    }

    @Test
    fun `tasks from backups made before phase 12 keep repeating overdue notices`() {
        val json = """{"id":1,"itemId":1,"name":"Control","advanceDays":7,"createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"}"""
        assertTrue(BackupFormat.json.decodeFromString(TaskDto.serializer(), json).repeatOverdue)
    }

    @Test
    fun `importing replaces what was there`() = runTest {
        seed()
        val zip = exported()
        target.newItem("Filtro de ducha")
        target.backupImporter.restore { ByteArrayInputStream(zip) }
        assertEquals(listOf("Auto", "Dentista", "Kinesiólogo"), target.items.getAll().map { it.name }.sorted())
    }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun manifest(version: Int = BackupFormat.FORMAT_VERSION, format: String = BackupFormat.FORMAT) =
        """{"format":"$format","formatVersion":$version,"exportedAt":"2026-11-19T15:00:00Z","counts":{}}"""

    @Test
    fun `a zip with paths outside the backup is refused and changes nothing`() = runTest {
        val evil = zip("manifest.json" to manifest(), "data.json" to "{}", "../../shared_prefs/x.xml" to "<x/>")
        assertEquals(ImportBackupResult.Damaged, target.backupImporter.restore { ByteArrayInputStream(evil) })
        val nested = zip("manifest.json" to manifest(), "data.json" to "{}", "attachments/../../x.jpg" to "x")
        assertEquals(ImportBackupResult.Damaged, target.backupImporter.restore { ByteArrayInputStream(nested) })
        val absolute = zip("manifest.json" to manifest(), "/data/x" to "x")
        assertEquals(ImportBackupResult.Damaged, target.backupImporter.restore { ByteArrayInputStream(absolute) })

        assertEquals(11, target.categories.getAll().size)
        assertFalse(File(target.context.filesDir.parentFile, "shared_prefs/x.xml").exists())
    }

    @Test
    fun `a backup from a newer version is refused`() = runTest {
        val future = zip("manifest.json" to manifest(version = BackupFormat.FORMAT_VERSION + 1), "data.json" to "{}")
        assertEquals(BackupCheck.NewerVersion, target.backupImporter.check { ByteArrayInputStream(future) })
        assertEquals(ImportBackupResult.NewerVersion, target.backupImporter.restore { ByteArrayInputStream(future) })
        assertEquals(11, target.categories.getAll().size)
    }

    @Test
    fun `other files are not backups, and broken data changes nothing`() = runTest {
        assertEquals(BackupCheck.NotABackup, target.backupImporter.check { ByteArrayInputStream("hola".toByteArray()) })
        assertEquals(BackupCheck.NotABackup, target.backupImporter.check { ByteArrayInputStream(zip("notas.txt" to "hola")) })
        val other = zip("manifest.json" to manifest(format = "otra-app"))
        assertEquals(BackupCheck.NotABackup, target.backupImporter.check { ByteArrayInputStream(other) })

        // An entry whose task is not in the backup.
        val broken = """
            {"categories":[{"id":1,"name":"Hogar","emoji":"🏠","createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"}],
             "items":[{"id":1,"categoryId":1,"name":"Filtro","createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"}],
             "entries":[{"id":1,"itemId":1,"taskId":9,"date":"2026-05-10","createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"}]}
        """.trimIndent()
        assertEquals(ImportBackupResult.Damaged, target.backupImporter.restore { ByteArrayInputStream(zip("manifest.json" to manifest(), "data.json" to broken)) })
        val badDate = broken.replace("2026-05-10", "10-05-2026")
        assertEquals(ImportBackupResult.Damaged, target.backupImporter.restore { ByteArrayInputStream(zip("manifest.json" to manifest(), "data.json" to badDate)) })
        assertEquals(11, target.categories.getAll().size)
    }
}
