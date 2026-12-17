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
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ItemDraft
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveItemResult
import cl.francisco.bitacora.domain.usecase.SaveTask
import cl.francisco.bitacora.domain.usecase.TaskDraft
import cl.francisco.bitacora.testutil.d
import cl.francisco.bitacora.testutil.textField
import cl.francisco.bitacora.testutil.waitForNode
import cl.francisco.bitacora.testutil.waitForText
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.inject.Inject

/** Phase 3 (SPEC §15) and the Upcoming UI test of SPEC §14. Today is 19-11-2026. */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class UpcomingFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var saveItem: SaveItem

    @Inject
    lateinit var saveTask: SaveTask

    @Inject
    lateinit var saveEntry: SaveEntry

    @Before
    fun setUp() = hilt.inject()

    private fun text(id: Int) = compose.activity.getString(id)

    @Test
    fun `the shower filter shows up in Upcoming with the right date`() {
        // Create the item.
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText(text(R.string.items_add))
        compose.onNodeWithText(text(R.string.items_add)).performClick()
        compose.waitForNode(textField(text(R.string.item_form_name)))
        compose.onNode(textField(text(R.string.item_form_name))).performTextInput("Filtro de ducha")
        compose.onNodeWithText("Hogar", substring = true).performClick()
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        // Record today's change and make it repeat every 6 months from the entry form (RF-09).
        compose.waitForText(text(R.string.item_history_empty))
        compose.onNodeWithText(text(R.string.action_record)).performClick()
        compose.waitForNode(textField(text(R.string.entry_field_task)))
        compose.onNode(textField(text(R.string.entry_field_task))).performTextInput("Cambio de filtro")
        compose.onNodeWithText(text(R.string.entry_next_repeat)).performScrollTo().performClick()
        compose.onNode(textField(text(R.string.repeat_every))).performScrollTo().performTextInput("6")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(textField(text(R.string.entry_field_task))).fetchSemanticsNodes().isEmpty()
        }

        // The detail shows the repetition and the next date.
        compose.waitForText("Cada 6 meses", substring = true)
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText(text(R.string.tab_upcoming)).performClick()

        // 19-11-2026 + 6 months: "Más adelante", collapsed until opened.
        val later = text(R.string.format_group_count).format(text(R.string.group_later), 1)
        compose.waitForText(later)
        compose.onNodeWithText(later).performClick()
        compose.waitForText("en 6 meses · 19-05-2027")
        compose.onNodeWithText("Cambio de filtro").assertExists()
    }

    @Test
    fun `recording from the card's sheet updates the card`() {
        runBlocking {
            val home = requireNotNull(categories.findByName("Hogar")).id
            val itemId = (saveItem(ItemDraft(categoryId = home, name = "Filtro de ducha")) as SaveItemResult.Saved).itemId
            saveTask(TaskDraft(itemId = itemId, name = "Cambio de filtro", recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))))
            // Due 10-11-2026: overdue.
            saveEntry(EntryDraft(itemId = itemId, taskName = "Cambio de filtro", date = d("10-05-2026")))
        }
        val overdue = text(R.string.format_group_count).format(text(R.string.group_overdue), 1)
        compose.waitForText(overdue)

        compose.onNodeWithText("Cambio de filtro").performClick()
        val sheetRecord = hasText(text(R.string.action_record)) and hasAnyAncestor(isDialog())
        compose.waitForNode(sheetRecord)
        compose.onNode(sheetRecord).performClick()

        // The form opens with the task and today's date.
        compose.waitForNode(textField(text(R.string.entry_field_task)))
        compose.onNodeWithText("Cambio de filtro").assertExists()
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        val later = text(R.string.format_group_count).format(text(R.string.group_later), 1)
        compose.waitForText(later)
        compose.waitUntil(10_000) { compose.onAllNodesWithText(overdue).fetchSemanticsNodes().isEmpty() }
    }
}
