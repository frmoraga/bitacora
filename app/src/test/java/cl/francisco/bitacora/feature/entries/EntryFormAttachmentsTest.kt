package cl.francisco.bitacora.feature.entries

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.SaveEntryResult
import cl.francisco.bitacora.navigation.EntryFormDestination
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.afterProcessDeath
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Attachments in the entry form (RF-19, RF-20), with real files processed by the importer. */
@RunWith(AndroidJUnit4::class)
class EntryFormAttachmentsTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var car: Item
    private lateinit var source: File

    @Before
    fun setUp() = runTest {
        app = TestApp()
        car = app.newItem("Auto", "Vehículos")
        source = File(app.context.cacheDir, "fuente").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        listOf(app.storage.pendingDirectory, app.storage.directory, source).forEach { it.deleteRecursively() }
        app.close()
    }

    private fun viewModel(handle: SavedStateHandle) = EntryFormViewModel(
        savedStateHandle = handle,
        items = app.items,
        categories = app.categories,
        tasks = app.tasks,
        entries = app.entries,
        reminders = app.reminders,
        readings = app.readings,
        attachments = app.attachments,
        storage = app.storage,
        importer = app.importer,
        saveEntry = app.saveEntry,
        permissionRequester = app.permissionRequester,
        appScope = app.appScope,
        time = app.time,
    )

    private fun newEntry() = SavedStateHandle(route = EntryFormDestination(itemId = car.id))

    private suspend fun EntryFormViewModel.loaded() = uiState.first { !it.loading && it.itemName.isNotEmpty() }

    private suspend fun EntryFormViewModel.idle(attachments: Int) =
        uiState.first { it.importing == 0 && it.attachments.size == attachments }

    private fun pdf(name: String, content: String = "%PDF-1.4\n% $name\n"): Uri =
        Uri.fromFile(File(source, name).apply { writeText(content) })

    /** Clears the ViewModel the way leaving the screen does. */
    private fun clear(viewModel: EntryFormViewModel) {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
        }
        ViewModelProvider(store, factory)[EntryFormViewModel::class.java]
        store.clear()
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
    }

    @Test
    fun `a picked PDF is processed, shown and saved with the entry`() = runTest {
        val vm = viewModel(newEntry())
        vm.loaded()
        vm.onTaskNameChange("Revisión técnica")
        vm.onPdfPicked(pdf("Certificado.pdf"))

        val state = vm.idle(attachments = 1)
        val tile = state.attachments.single()
        assertEquals("Certificado.pdf", tile.displayName)
        assertTrue(tile.isPdf)
        assertNull(tile.attachmentId)
        assertTrue(tile.file.exists())
        assertTrue(state.hasChanges)

        vm.onSave()
        vm.uiState.first { it.saved }
        val task = requireNotNull(app.tasks.findByName(car.id, "Revisión técnica"))
        val entry = app.entries.getByTask(task.id).single()
        val row = app.attachments.getByEntry(entry.id).single()
        assertEquals("Certificado.pdf", row.displayName)
        assertEquals(tile.file.name, row.fileName)
        assertEquals(listOf(row.fileName), app.attachmentFiles.committed)
    }

    @Test
    fun `an unreadable PDF leaves a notice and nothing attached`() = runTest {
        val vm = viewModel(newEntry())
        vm.loaded()
        vm.onPdfPicked(pdf("Falso.pdf", content = "<html></html>"))
        val state = vm.uiState.first { it.attachmentNotice != null }
        assertEquals(AttachmentNotice.Unreadable("Falso.pdf"), state.attachmentNotice)
        assertEquals(emptyList<Any>(), state.attachments)
        assertFalse(state.hasChanges)
    }

    @Test
    fun `removing a pending attachment deletes its file right away`() = runTest {
        val vm = viewModel(newEntry())
        vm.loaded()
        vm.onPdfPicked(pdf("Certificado.pdf"))
        val tile = vm.idle(attachments = 1).attachments.single()

        vm.onRemoveAttachment(tile.key)

        assertEquals(emptyList<Any>(), vm.idle(attachments = 0).attachments)
        waitUntil { !tile.file.exists() }
        assertFalse(tile.file.exists())
    }

    @Test
    fun `a saved attachment is removed only when the entry is saved`() = runTest {
        val pending = listOf("boleta", "informe").map { PendingAttachment("$it.pdf", "$it.pdf", Attachment.MIME_PDF, 10) }
        val saved = app.saveEntry(
            EntryDraft(itemId = car.id, taskName = "Cambio de aceite", date = d("10-07-2026"), newAttachments = pending),
        ) as SaveEntryResult.Saved
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = car.id, entryId = saved.entryId)))
        vm.loaded()
        val tiles = vm.idle(attachments = 2).attachments
        // Their files are not on disk in this test: the form says so instead of failing.
        assertFalse(tiles.first().available)

        vm.onRemoveAttachment(tiles.last().key)
        assertEquals(listOf("boleta.pdf"), vm.idle(attachments = 1).attachments.map { it.displayName })
        assertEquals(2, app.attachments.getByEntry(saved.entryId).size)

        vm.onSave()
        vm.uiState.first { it.saved }
        assertEquals(listOf("boleta.pdf"), app.attachments.getByEntry(saved.entryId).map { it.fileName })
        assertEquals(listOf("informe.pdf"), app.attachmentFiles.deleted)
    }

    @Test
    fun `no more than 10 attachments can be picked`() = runTest {
        val nine = (1..9).map { PendingAttachment("f$it.jpg", "f$it.jpg", Attachment.MIME_JPEG, 10) }
        val saved = app.saveEntry(
            EntryDraft(itemId = car.id, taskName = "Choque", date = d("10-07-2026"), newAttachments = nine),
        ) as SaveEntryResult.Saved
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = car.id, entryId = saved.entryId)))
        vm.loaded()
        vm.idle(attachments = 9)

        vm.onPdfPicked(pdf("Parte.pdf"))
        assertFalse(vm.idle(attachments = 10).canAddAttachments)

        vm.onPdfPicked(pdf("Otro.pdf"))
        assertEquals(AttachmentNotice.LimitReached(0), vm.uiState.first { it.attachmentNotice != null }.attachmentNotice)
        vm.onImagesPicked(listOf(pdf("a.jpg"), pdf("b.jpg")))
        val state = vm.uiState.value
        assertEquals(0, state.importing)
        assertEquals(10, state.attachments.size)
    }

    @Test
    fun `pending attachments survive process death and go when leaving without saving`() = runTest {
        val handle = newEntry()
        val vm = viewModel(handle)
        vm.loaded()
        vm.onTaskNameChange("Revisión técnica")
        vm.onPdfPicked(pdf("Certificado.pdf"))
        val file = vm.idle(attachments = 1).attachments.single().file

        val restored = viewModel(handle.afterProcessDeath())
        assertEquals(listOf("Certificado.pdf"), restored.idle(attachments = 1).attachments.map { it.displayName })

        clear(restored)
        waitUntil { !file.exists() }
        assertFalse(file.exists())
    }

    @Test
    fun `after saving, leaving keeps the files`() = runTest {
        val vm = viewModel(newEntry())
        vm.loaded()
        vm.onTaskNameChange("Revisión técnica")
        vm.onPdfPicked(pdf("Certificado.pdf"))
        val file = vm.idle(attachments = 1).attachments.single().file
        vm.onSave()
        vm.uiState.first { it.saved }

        clear(vm)
        Thread.sleep(200)
        // TestApp's fake does not move files: still in the pending folder, and not discarded.
        assertTrue(file.exists())
    }

    @Test
    fun `without a camera app the form says so`() = runTest {
        val vm = viewModel(newEntry())
        vm.loaded()
        vm.onPhotoTaken(true)
        vm.onCameraUnavailable()
        val state = vm.uiState.first { it.attachmentNotice != null }
        assertEquals(AttachmentNotice.NoCamera, state.attachmentNotice)
        assertEquals(0, state.importing)
    }
}
