package cl.francisco.bitacora.feature

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.testutil.d
import cl.francisco.bitacora.testutil.textField
import cl.francisco.bitacora.testutil.waitForNode
import cl.francisco.bitacora.testutil.waitForText
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.inject.Inject

/** Phase 2 is done when you can create "Filtro de ducha" and record changes (SPEC §15). */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class ShowerFilterFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var items: ItemRepository

    @Inject
    lateinit var tasks: TaskRepository

    @Inject
    lateinit var entries: EntryRepository

    @Before
    fun setUp() = hilt.inject()

    private fun text(id: Int) = compose.activity.getString(id)

    @Test
    fun `create Filtro de ducha and record two filter changes`() {
        // Items tab, empty at first.
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText(text(R.string.items_add))
        compose.onNodeWithText(text(R.string.items_add)).performClick()

        // Item form.
        compose.waitForNode(textField(text(R.string.item_form_name)))
        compose.onNode(textField(text(R.string.item_form_name))).performTextInput("Filtro de ducha")
        compose.onNodeWithText("Hogar", substring = true).performClick()
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        // The new item opens in place of the form.
        compose.waitForText(text(R.string.item_history_empty))
        recordFilterChange(taskName = "Cambio de filtro", detail = "Marca Aqua")
        compose.waitForText("Marca Aqua")

        // Same task typed differently: no second task is created.
        recordFilterChange(taskName = "cambio de FILTRO", detail = "Repuesto genérico")
        compose.waitForText("Repuesto genérico")
        compose.onNodeWithText("Marca Aqua").assertIsDisplayed()

        runBlocking {
            val shower = items.getAll().single()
            assertEquals("Filtro de ducha", shower.name)
            val filterTasks = tasks.getByItem(shower.id)
            assertEquals(listOf("Cambio de filtro"), filterTasks.map { it.name })
            val recorded = entries.getByTask(filterTasks.single().id)
            assertEquals(2, recorded.size)
            assertEquals(listOf(d("19-11-2026")), recorded.map { it.date }.distinct())
        }

        // Back in the list, the row shows the last activity.
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.waitForText("Cambio de filtro · hoy")
        compose.onNodeWithText("Filtro de ducha").assertIsDisplayed()
    }

    private fun recordFilterChange(taskName: String, detail: String) {
        compose.onNodeWithText(text(R.string.action_record)).performClick()
        compose.waitForNode(textField(text(R.string.entry_field_task)))
        compose.onNode(textField(text(R.string.entry_field_task))).performTextInput(taskName)
        compose.onNode(textField(text(R.string.entry_field_description))).performTextInput(detail)
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        // The typed detail is also in the form itself: wait until the form is gone.
        compose.waitUntil(10_000) {
            compose.onAllNodes(textField(text(R.string.entry_field_task))).fetchSemanticsNodes().isEmpty()
        }
    }
}
