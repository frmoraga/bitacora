package cl.francisco.bitacora.feature.backup

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.navigation.BackupDestination
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** "Respaldo" (RF-27, RF-28), through files picked with the system picker. Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class BackupViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var folder: File

    @Before
    fun setUp() {
        app = TestApp()
        folder = File(app.context.cacheDir, "destino").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        folder.deleteRecursively()
        app.close()
    }

    private fun viewModel(export: Boolean = false) = BackupViewModel(
        SavedStateHandle(route = BackupDestination(export)),
        app.settings,
        app.backupExporter,
        app.backupImporter,
        app.time,
    )

    @Test
    fun `export saves the zip, records the date, and the same file imports after asking`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Cambio de filtro", date = d("10-05-2026")))
        val vm = viewModel()
        val first = vm.uiState.first()
        assertEquals("bitacora-2026-11-19.zip", first.suggestedFileName)
        assertNull(first.lastBackupAt)
        assertFalse(first.startExport)

        val zip = File(folder, first.suggestedFileName)
        vm.onExportTo(Uri.fromFile(zip))
        assertEquals(BackupMessage.Exported, vm.uiState.first { it.message != null }.message)
        assertTrue(zip.length() > 0)
        assertNotNull(vm.uiState.first { it.lastBackupAt != null }.lastBackupAt)
        vm.onMessageShown()

        vm.onImportPicked(Uri.fromFile(zip))
        val summary = requireNotNull(vm.uiState.first { it.pendingImport != null }.pendingImport)
        assertEquals(1, summary.items)
        assertEquals(1, summary.entries)
        vm.onConfirmImport()
        val done = vm.uiState.first { it.message != null }
        assertTrue(done.message is BackupMessage.Imported)
        assertNull(done.pendingImport)
        assertNull(done.working)
        assertEquals(listOf("Filtro de ducha"), app.items.getAll().map { it.name })
    }

    @Test
    fun `cancelling the import changes nothing, and other files are refused`() = runTest {
        val vm = viewModel()
        val zip = File(folder, "r.zip")
        vm.onExportTo(Uri.fromFile(zip))
        vm.uiState.first { it.message != null }
        vm.onMessageShown()
        app.newItem("Auto", "Vehículos")

        vm.onImportPicked(Uri.fromFile(zip))
        vm.uiState.first { it.pendingImport != null }
        vm.onCancelImport()
        assertNull(vm.uiState.first { it.pendingImport == null }.pendingImport)
        assertEquals(listOf("Auto"), app.items.getAll().map { it.name })

        val text = File(folder, "notas.txt").apply { writeText("hola") }
        vm.onImportPicked(Uri.fromFile(text))
        assertEquals(BackupMessage.NotABackup, vm.uiState.first { it.message != null }.message)
    }

    @Test
    fun `from the notice of Upcoming the picker opens once`() = runTest {
        val vm = viewModel(export = true)
        assertTrue(vm.uiState.first().startExport)
        vm.onAutoExportStarted()
        assertFalse(vm.uiState.first { !it.startExport }.startExport)
    }
}
