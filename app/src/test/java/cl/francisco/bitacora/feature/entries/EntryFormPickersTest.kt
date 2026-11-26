package cl.francisco.bitacora.feature.entries

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.navigation.EntryFormDestination
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.waitForText
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The pickers of the entry form reach the ViewModel (RF-19). The system pickers are replaced by a
 * registry that answers at once with files of the test.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EntryFormPickersTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var app: TestApp
    private lateinit var source: File
    private lateinit var viewModel: EntryFormViewModel
    private val launched = mutableListOf<String>()

    @Before
    fun setUp() {
        app = TestApp()
        source = File(app.context.cacheDir, "fuente").apply { mkdirs() }
        val itemId = runBlocking { app.newItem("Auto", "Vehículos").id }
        viewModel = EntryFormViewModel(
            savedStateHandle = SavedStateHandle(route = EntryFormDestination(itemId = itemId)),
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
    }

    @After
    fun tearDown() {
        listOf(app.storage.pendingDirectory, source).forEach { it.deleteRecursively() }
        app.close()
    }

    private val pdf: Uri by lazy { Uri.fromFile(File(source, "Certificado.pdf").apply { writeText("%PDF-1.4\n") }) }

    private val photo: Uri by lazy {
        val file = File(source, "Taller.jpg")
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        Uri.fromFile(file)
    }

    /** Answers every launch right away, as if the user had picked [pdf] or [photo]. */
    private val registry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            val result: Any? = when (contract) {
                is ActivityResultContracts.OpenDocument -> {
                    launched += "pdf:" + (input as Array<*>).joinToString()
                    pdf
                }
                is ActivityResultContracts.PickMultipleVisualMedia -> {
                    launched += "gallery"
                    listOf(photo)
                }
                else -> null
            }
            dispatchResult(requestCode, result)
        }
    }

    private fun setContent() {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                BitacoraTheme(dynamicColor = false) { EntryFormRoute(onClose = {}, onEditRepetition = {}, viewModel = viewModel) }
            }
        }
    }

    @Test
    fun `a PDF and a gallery photo show up as removable tiles`() {
        setContent()
        compose.waitForText("PDF")
        compose.onNodeWithText("PDF").performScrollTo().performClick()
        compose.waitForText("Certificado.pdf")

        compose.onNodeWithText("Galería").performScrollTo().performClick()
        compose.waitForText("Taller.jpg")

        assertEquals(listOf("pdf:application/pdf", "gallery"), launched)
        assertEquals(listOf("Certificado.pdf", "Taller.jpg"), viewModel.uiState.value.attachments.map { it.displayName })

        compose.onNodeWithContentDescription("Quitar «Certificado.pdf»").performClick()
        compose.waitUntil(5_000) { viewModel.uiState.value.attachments.size == 1 }
    }
}
