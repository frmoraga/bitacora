package cl.francisco.bitacora.feature

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ItemDraft
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveItemResult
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

/**
 * Phase 7 is done when "medico" finds "Médico" and the Auto template is filled in under a minute;
 * phase 12, when the air conditioner's cleaning goes to every 8 months, is done with "Lo hice hoy"
 * and its form says when it notifies (SPEC §15). Today is 19-11-2026.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class TemplateFlowTest {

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

    @Before
    fun setUp() = hilt.inject()

    private fun text(id: Int) = compose.activity.getString(id)

    /** SPEC §14: Plantilla Auto, aceite el 10-07-2026 a 45.400 km, Próximos lo muestra para el 10-01-2027. */
    @Test
    fun `the Auto template with the last oil change shows the next one in Upcoming`() {
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText(text(R.string.action_use_template))
        compose.onNodeWithText(text(R.string.action_use_template)).performClick()
        compose.waitForText(text(R.string.template_blank))
        // The list is long: the search brings the car up ("auto" also finds "Riego automático").
        compose.onNode(hasSetTextAction()).performTextInput("auto")
        compose.waitForText(text(R.string.template_car))
        compose.onNodeWithText(text(R.string.template_car)).performClick()
        compose.waitForText(text(R.string.starting_point_title))

        // The first task is the oil change: its date through the picker, typed in input mode.
        compose.onAllNodesWithContentDescription(text(R.string.action_choose_date))[0].performClick()
        compose.waitForNode(hasContentDescription("Switch to text input mode"))
        compose.onNodeWithContentDescription("Switch to text input mode").performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("07102026")
        compose.onNode(hasText(text(R.string.action_ok)) and hasAnyAncestor(isDialog())).performClick()
        compose.waitForText("10-07-2026", substring = true)

        val kmThen = text(R.string.starting_point_meter_then).format(text(R.string.meter_label_km))
        compose.onAllNodes(textField(kmThen))[0].performScrollTo().performTextInput("45400")
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        // The new item opens, with the km of the oil change as its first reading.
        compose.waitForText("45.400 km · actualizado hace 4 meses")
        compose.onNodeWithText("Cada 6 meses o 10.000 km · aviso 14 días antes").assertExists()

        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNodeWithText(text(R.string.tab_upcoming)).performClick()
        val later = "${text(R.string.group_later)} (1)"
        compose.waitForText(later)
        compose.onNodeWithText(later).performClick()
        compose.waitForText(text(R.string.template_task_oil_change))
        compose.onNodeWithText("10-01-2027", substring = true).assertExists()
    }

    @Test
    fun `the cleaning changed to every 8 months is done today and its form says when it notifies`() {
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText(text(R.string.action_use_template))
        compose.onNodeWithText(text(R.string.action_use_template)).performClick()
        compose.waitForText(text(R.string.template_blank))
        compose.onNode(hasSetTextAction()).performTextInput("aire")
        compose.waitForText(text(R.string.template_air_conditioner))
        compose.onNodeWithText(text(R.string.template_air_conditioner)).performClick()
        compose.waitForText(text(R.string.starting_point_title))

        // "Cambiar" on the first task, "Limpieza de filtros": every 8 months instead of 3.
        compose.waitForText("Cada 3 meses · aviso 7 días antes")
        compose.onAllNodesWithText(text(R.string.starting_point_change))[0].performClick()
        compose.onNode(textField(text(R.string.repeat_every))).performTextReplacement("8")
        compose.onNodeWithText(text(R.string.starting_point_change_done)).performClick()
        compose.waitForText("Cada 8 meses · aviso 7 días antes")
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        // The new item explains how it works until the first entry.
        compose.waitForText(text(R.string.item_detail_hint))
        compose.onNodeWithText("Cada 8 meses · aviso 7 días antes").assertExists()
        val cleaning = text(R.string.template_task_filter_cleaning)
        val doneToday = hasContentDescription(text(R.string.task_done_today_named).format(cleaning))
        compose.onNode(doneToday).performClick()
        compose.waitForText(text(R.string.task_done_today_already))
        compose.waitForText(text(R.string.task_last_entry).format("hoy"))
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text(R.string.item_detail_hint)).fetchSemanticsNodes().isEmpty() }

        // The pencil opens the task form, which says when it will notify.
        compose.onNodeWithContentDescription(text(R.string.task_edit_named).format(cleaning)).performClick()
        compose.waitForText(
            "Toca el 19-07-2027. Te avisaré el 12-07-2027 (7 días antes) y ese mismo día, a las 09:00. " +
                "Si se te pasa, te volveré a avisar cada 7 días hasta que lo anotes.",
        )
        compose.onNodeWithText(text(R.string.task_form_repeat_overdue)).performScrollTo().performClick()
        compose.waitForText("Si se te pasa, no volveré a avisar.", substring = true)
    }

    @Test
    fun `search from Upcoming finds Medico typing medico`() {
        runBlocking {
            val health = requireNotNull(categories.findByName("Salud")).id
            val vehicles = requireNotNull(categories.findByName("Vehículos")).id
            val doctor = (saveItem(ItemDraft(categoryId = health, name = "Médico general")) as SaveItemResult.Saved).itemId
            val car = (saveItem(ItemDraft(categoryId = vehicles, name = "Auto")) as SaveItemResult.Saved).itemId
            saveEntry(EntryDraft(itemId = doctor, taskName = "Consulta", date = d("02-10-2026"), outcome = "Todo bien"))
            saveEntry(EntryDraft(itemId = car, taskName = "Cambio de aceite", date = d("10-11-2026")))
        }

        // The search button of Upcoming opens History with the search box focused.
        compose.onNodeWithContentDescription(text(R.string.action_search)).performClick()
        val search = hasSetTextAction() and hasText(text(R.string.history_search_hint))
        compose.waitForText("noviembre 2026")
        compose.onNode(search).assertIsFocused()
        compose.onNode(search).performTextInput("medico")

        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Cambio de aceite")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Consulta").assertExists()
        compose.onNodeWithText("octubre 2026").assertExists()
        compose.onNodeWithText("Todo bien").performClick()
        compose.waitForText(text(R.string.entry_field_outcome))
    }
}
