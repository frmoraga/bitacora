package cl.francisco.bitacora.feature

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ItemDraft
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveItemResult
import cl.francisco.bitacora.testutil.d
import cl.francisco.bitacora.testutil.waitForText
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.inject.Inject

/** Attachments are seen, opened and deleted with their entry (SPEC §14 checklist, phase 6). */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class AttachmentFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var saveItem: SaveItem

    @Inject
    lateinit var saveEntry: SaveEntry

    @Inject
    lateinit var storage: AttachmentStorage

    @Inject
    lateinit var attachments: AttachmentRepository

    @Before
    fun setUp() = hilt.inject()

    @After
    fun tearDown() {
        listOf(storage.directory, storage.pendingDirectory).forEach { it.deleteRecursively() }
    }

    private fun text(id: Int) = compose.activity.getString(id)

    /** An oil change with two photos and a PDF, saved the way the form does it. */
    private fun entryWithAttachments(missing: Set<String> = emptySet()) = runBlocking {
        val vehicles = requireNotNull(categories.findByName("Vehículos")).id
        val itemId = (saveItem(ItemDraft(categoryId = vehicles, name = "Auto")) as SaveItemResult.Saved).itemId
        val files = listOf(
            PendingAttachment("boleta.jpg", "Boleta.jpg", Attachment.MIME_JPEG, 1_000),
            PendingAttachment("taller.jpg", "Taller.jpg", Attachment.MIME_JPEG, 1_000),
            PendingAttachment("informe.pdf", "Informe.pdf", Attachment.MIME_PDF, 900),
        )
        files.filterNot { it.fileName in missing }.forEach { storage.pendingFile(it.fileName).apply { parentFile?.mkdirs() }.writeText("%PDF-1.4") }
        saveEntry(EntryDraft(itemId = itemId, taskName = "Cambio de aceite", date = d("10-07-2026"), newAttachments = files))
    }

    private fun openEntry() {
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText("Auto")
        compose.onNodeWithText("Auto").performClick()
        compose.waitForText("Cambio de aceite")
        compose.onNodeWithText("Cambio de aceite").performClick()
        compose.waitForText(text(R.string.entry_field_attachments))
    }

    @Test
    fun `photos open in the viewer and everything goes with the entry`() {
        entryWithAttachments()
        assertTrue(storage.file("boleta.jpg").exists())
        openEntry()

        compose.onNodeWithText("Informe.pdf").performScrollTo().assertExists()
        compose.onNodeWithText("1 KB").assertExists()
        compose.onNodeWithContentDescription("Compartir «Informe.pdf»").assertExists()

        compose.onNodeWithContentDescription("Ver «Taller.jpg»").performScrollTo().performClick()
        compose.waitForText("2 de 2")
        compose.onNodeWithText("Taller.jpg").assertExists()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()

        compose.waitForText(text(R.string.entry_field_attachments))
        compose.onNodeWithContentDescription(text(R.string.action_delete)).performClick()
        compose.onNode(hasText(text(R.string.action_delete)) and hasAnyAncestor(isDialog())).performClick()
        // The detail closes; the files go after the rows. A condition that does not touch the UI
        // has to let the main thread run, or the deletion never gets there.
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text(R.string.entry_field_attachments)).fetchSemanticsNodes().isEmpty() }
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            !storage.file("informe.pdf").exists()
        }
        assertTrue(runBlocking { attachments.getAllFileNames() }.isEmpty())
        assertFalse(storage.file("boleta.jpg").exists())
        assertFalse(storage.file("taller.jpg").exists())
    }

    @Test
    fun `an attachment without its file says to import the backup`() {
        entryWithAttachments(missing = setOf("boleta.jpg"))
        openEntry()
        compose.onNodeWithText(text(R.string.attachment_unavailable)).performScrollTo().assertExists()
    }
}
