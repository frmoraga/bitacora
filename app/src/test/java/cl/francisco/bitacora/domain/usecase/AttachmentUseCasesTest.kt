package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** Attachments of an entry (RF-19, RF-20) and files and rows in step (SPEC §10). */
@RunWith(AndroidJUnit4::class)
class AttachmentUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var car: Item

    @Before
    fun setUp() = runTest {
        app = TestApp()
        car = app.newItem("Auto", "Vehículos")
    }

    @After
    fun tearDown() = app.close()

    private fun pending(name: String, pdf: Boolean = false) = PendingAttachment(
        fileName = "$name.${if (pdf) "pdf" else "jpg"}",
        displayName = if (pdf) "$name.pdf" else "$name.jpg",
        mimeType = if (pdf) Attachment.MIME_PDF else Attachment.MIME_JPEG,
        sizeBytes = 1_000,
    )

    private fun draft(vararg attachments: PendingAttachment, entryId: Long? = null, remove: Set<Long> = emptySet()) = EntryDraft(
        entryId = entryId,
        itemId = car.id,
        taskName = "Cambio de aceite",
        date = d("10-07-2026"),
        newAttachments = attachments.toList(),
        removeAttachmentIds = remove,
    )

    @Test
    fun `new attachments get their rows and their files move in first`() = runTest {
        val saved = app.saveEntry(draft(pending("boleta"), pending("informe", pdf = true))) as SaveEntryResult.Saved

        val rows = app.attachments.getByEntry(saved.entryId)
        assertEquals(listOf("boleta.jpg", "informe.pdf"), rows.map { it.fileName })
        assertEquals(listOf("boleta.jpg", "informe.pdf"), rows.map { it.displayName })
        assertEquals(listOf(Attachment.MIME_JPEG, Attachment.MIME_PDF), rows.map { it.mimeType })
        assertEquals(listOf("boleta.jpg", "informe.pdf"), app.attachmentFiles.committed)
        assertTrue(app.attachmentFiles.rolledBack.isEmpty())
    }

    @Test
    fun `at most 10 per entry, counting the ones it already has`() = runTest {
        val eleven = (1..11).map { pending("foto$it") }.toTypedArray()
        assertEquals(SaveEntryResult.Invalid(setOf(EntryError.TOO_MANY_ATTACHMENTS)), app.saveEntry(draft(*eleven)))

        val nine = (1..9).map { pending("foto$it") }.toTypedArray()
        val saved = app.saveEntry(draft(*nine)) as SaveEntryResult.Saved
        app.attachmentFiles.committed.clear()

        val twoMore = draft(pending("a"), pending("b"), entryId = saved.entryId)
        assertEquals(SaveEntryResult.Invalid(setOf(EntryError.TOO_MANY_ATTACHMENTS)), app.saveEntry(twoMore))
        // The files go back to the pending folder and nothing changed.
        assertEquals(listOf("a.jpg", "b.jpg"), app.attachmentFiles.rolledBack)
        assertEquals(9, app.attachments.getByEntry(saved.entryId).size)

        // Removing one makes room.
        val first = app.attachments.getByEntry(saved.entryId).first()
        val swap = draft(pending("a"), entryId = saved.entryId, remove = setOf(first.id))
        assertTrue(app.saveEntry(swap) is SaveEntryResult.Saved)
        assertEquals(9, app.attachments.getByEntry(saved.entryId).size)
    }

    @Test
    fun `removed attachments lose their row in the transaction and their file after it`() = runTest {
        val saved = app.saveEntry(draft(pending("boleta"), pending("informe", pdf = true))) as SaveEntryResult.Saved
        val (receipt, report) = app.attachments.getByEntry(saved.entryId)

        app.saveEntry(draft(entryId = saved.entryId, remove = setOf(report.id)))

        assertEquals(listOf(receipt.id), app.attachments.getByEntry(saved.entryId).map { it.id })
        assertEquals(listOf("informe.pdf"), app.attachmentFiles.deleted)
    }

    @Test
    fun `when the transaction fails the files go back to the pending folder`() = runTest {
        val failing = object : AttachmentRepository by app.attachments {
            override suspend fun insert(attachment: Attachment): Long = throw IOException("disco lleno")
        }
        val saveEntry = SaveEntry(
            app.transaction, app.items, app.tasks, app.entries, app.readings, app.reminders, failing,
            app.recalculate, app.settings, app.attachmentFiles, app.changes, app.time,
        )

        try {
            saveEntry(draft(pending("boleta")))
            fail("The insert should have failed")
        } catch (_: IOException) {
        }

        assertEquals(listOf("boleta.jpg"), app.attachmentFiles.committed)
        assertEquals(listOf("boleta.jpg"), app.attachmentFiles.rolledBack)
        // The entry and its new task were rolled back with it.
        assertNull(app.tasks.findByName(car.id, "Cambio de aceite"))
    }

    @Test
    fun `deleting the entry deletes its attachment files after the rows`() = runTest {
        val saved = app.saveEntry(draft(pending("boleta"), pending("informe", pdf = true))) as SaveEntryResult.Saved
        assertTrue(app.deleteEntry(saved.entryId))
        assertEquals(listOf("boleta.jpg", "informe.pdf"), app.attachmentFiles.deleted)
        assertEquals(0, app.count("attachments"))
    }

    @Test
    fun `the cleanup runs at most once a day with the names in the database`() = runTest {
        app.saveEntry(draft(pending("boleta")))

        assertEquals(0, app.cleanUpAttachmentFiles())
        assertEquals(listOf(setOf("boleta.jpg")), app.attachmentFiles.cleanUps)
        assertEquals(d("19-11-2026"), app.settings.current().lastFilesCleanupOn)

        assertNull(app.cleanUpAttachmentFiles())
        assertEquals(1, app.attachmentFiles.cleanUps.size)

        app.time.today = d("20-11-2026")
        assertEquals(0, app.cleanUpAttachmentFiles())
        assertEquals(2, app.attachmentFiles.cleanUps.size)
    }
}
