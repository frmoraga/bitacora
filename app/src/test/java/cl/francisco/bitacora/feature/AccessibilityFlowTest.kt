package cl.francisco.bitacora.feature

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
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

/**
 * Section 9, "Criterios de UI": with dark mode and text at 200%, every screen opens and every
 * touchable element measures at least 48 dp.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp-night", fontScale = 2.0f)
@RunWith(AndroidJUnit4::class)
class AccessibilityFlowTest {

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
    fun setUp() {
        hilt.inject()
        runBlocking {
            val home = requireNotNull(categories.findByName("Hogar")).id
            val itemId = (saveItem(ItemDraft(categoryId = home, name = "Filtro de ducha")) as SaveItemResult.Saved).itemId
            saveTask(TaskDraft(itemId = itemId, name = "Cambio de filtro", recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))))
            saveEntry(EntryDraft(itemId = itemId, taskName = "Cambio de filtro", date = d("10-05-2026"), costClp = 12_990))
        }
    }

    private fun text(id: Int) = compose.activity.getString(id)

    /** Every node with a click action, with its touch area (which includes the 48 dp minimum padding). */
    private fun assertTouchTargets(screen: String) {
        compose.waitForIdle()
        val small = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().mapNotNull { node ->
            val bounds = node.touchBoundsInRoot
            val width = with(compose.density) { bounds.width.toDp() }
            val height = with(compose.density) { bounds.height.toDp() }
            // Nodes scrolled out of sight are not touchable either.
            if (width == 0.dp || height == 0.dp) return@mapNotNull null
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            if (width < MIN_TOUCH || height < MIN_TOUCH) "$label (${width.value.toInt()}x${height.value.toInt()} dp)" else null
        }
        check(small.isEmpty()) { "$screen: touch targets under 48 dp: $small" }
    }

    @Test
    fun `screens open at 200 percent text in dark mode with 48 dp touch targets`() {
        compose.waitForText(text(R.string.group_overdue), substring = true)
        assertTouchTargets("Próximos")

        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText("Filtro de ducha")
        assertTouchTargets("Elementos")

        compose.onNodeWithText("Filtro de ducha").performClick()
        compose.waitForText(text(R.string.spending_label))
        assertTouchTargets("Detalle de elemento")

        // The task card's "Registrar…" opens the full form.
        // At 200 % text the card may be below the fold.
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text(R.string.task_record_details)))
        compose.onNodeWithText(text(R.string.task_record_details)).performClick()
        compose.waitForText(text(R.string.entry_field_date))
        assertTouchTargets("Registrar")
        compose.onNodeWithContentDescription(text(R.string.action_close)).performClick()

        // The pencil of the card opens the task form, with its notices and the "Te avisaré…".
        compose.waitForText(text(R.string.spending_label))
        val edit = hasContentDescription(text(R.string.task_edit_named).format("Cambio de filtro"))
        compose.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(edit)
        compose.onNode(edit).performClick()
        compose.waitForText(text(R.string.task_form_notices))
        assertTouchTargets("Actividad")
        compose.onNodeWithContentDescription(text(R.string.action_close)).performClick()

        compose.waitForText(text(R.string.spending_label))
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        compose.waitForText("mayo 2026")
        assertTouchTargets("Historial")

        compose.onNodeWithContentDescription(text(R.string.action_settings)).performClick()
        compose.waitForText(text(R.string.settings_test_notification))
        assertTouchTargets("Ajustes")
    }

    private companion object {
        val MIN_TOUCH = 47.5.dp
    }
}
