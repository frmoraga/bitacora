package cl.francisco.bitacora.feature.entries

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.navigation.EntryFormDestination
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import cl.francisco.bitacora.testutil.textField
import cl.francisco.bitacora.testutil.waitForNode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp")
class EntryScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var app: TestApp

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() = app.close()

    /** SPEC §14: the entry form keeps what was typed when the screen is recreated. */
    @Test
    fun `the entry form keeps what was typed after recreation`() {
        val itemId = runBlocking { app.newItem("Filtro de ducha").id }
        val viewModel = EntryFormViewModel(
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
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            BitacoraTheme(dynamicColor = false) { EntryFormRoute(onClose = {}, onEditRepetition = {}, viewModel = viewModel) }
        }

        val taskLabel = context.getString(R.string.entry_field_task)
        val costLabel = context.getString(R.string.entry_field_cost)
        compose.waitForNode(textField(taskLabel))
        compose.onNode(textField(taskLabel)).performTextInput("Cambio de filtro")
        compose.onNode(textField(costLabel)).performTextInput("12990")
        compose.onNodeWithText("12.990").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Cambio de filtro").assertIsDisplayed()
        compose.onNodeWithText("12.990").assertIsDisplayed()
        assertEquals("12990", viewModel.uiState.value.fields?.cost)
    }

    @Test
    fun `share text lists the filled fields`() {
        val details = EntryDetails(
            entry = Entry(
                id = 1,
                itemId = 1,
                taskId = 1,
                date = d("10-07-2026"),
                description = "Aceite 5W-30",
                place = "Taller Ñuñoa",
                costClp = 42_990,
            ),
            itemName = "Auto",
            itemEmoji = "🚗",
            taskName = "Cambio de aceite",
        )
        assertEquals(
            "🚗 Auto: Cambio de aceite\n10-07-2026\nDetalle: Aceite 5W-30\nLugar o profesional: Taller Ñuñoa\nCosto: $42.990",
            context.resources.entryShareText(details),
        )
    }
}
