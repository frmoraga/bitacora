package cl.francisco.bitacora.feature

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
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
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ItemDraft
import cl.francisco.bitacora.domain.usecase.MeterReadingDraft
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveItemResult
import cl.francisco.bitacora.domain.usecase.SaveMeterReading
import cl.francisco.bitacora.domain.usecase.SaveTask
import cl.francisco.bitacora.domain.usecase.SaveTaskResult
import cl.francisco.bitacora.domain.usecase.TaskDraft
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

/** Phase 5 is done when the two cases of SPEC §5.4 look the same in the app. Today is 19-11-2026. */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class MeterFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var items: ItemRepository

    @Inject
    lateinit var readings: MeterReadingRepository

    @Inject
    lateinit var saveItem: SaveItem

    @Inject
    lateinit var saveTask: SaveTask

    @Inject
    lateinit var saveEntry: SaveEntry

    @Inject
    lateinit var saveMeterReading: SaveMeterReading

    @Before
    fun setUp() = hilt.inject()

    private fun text(id: Int) = compose.activity.getString(id)

    /** Oil "every 6 months or 10.000 km" changed on 10-07-2026 at 45.400 km, after [firstReading] on 10-01-2026. */
    private fun oilChange(name: String, firstReading: Long): Long = runBlocking {
        val vehicles = requireNotNull(categories.findByName("Vehículos")).id
        val itemId = (saveItem(ItemDraft(categoryId = vehicles, name = name, meterUnit = "km")) as SaveItemResult.Saved).itemId
        val oil = TaskDraft(
            itemId = itemId,
            name = "Cambio de aceite",
            recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000),
            advanceDays = 14,
        )
        val taskId = (saveTask(oil) as SaveTaskResult.Saved).taskId
        saveMeterReading(MeterReadingDraft(itemId = itemId, date = d("10-01-2026"), value = firstReading))
        saveEntry(EntryDraft(itemId = itemId, taskId = taskId, date = d("10-07-2026"), meterValue = 45_400))
        itemId
    }

    @Test
    fun `the two cases of 5_4 look the same in the app`() {
        oilChange("Auto", firstReading = 40_000)
        oilChange("Camioneta", firstReading = 34_540)

        // Both are more than 30 days away, in "Más adelante".
        val later = "${text(R.string.group_later)} (2)"
        compose.waitForText(later)
        compose.onNodeWithText(later).performClick()

        // Normal use: the date wins. Intense use: the km wins.
        compose.waitForText("10-01-2027", substring = true)
        compose.onNodeWithText("24-12-2026", substring = true).assertExists()
        compose.onNodeWithText("faltan ~6.062 km").assertExists()
        compose.onNodeWithText("faltan ~2.080 km").assertExists()
        // The last readings are from July: both cards ask for the km (RF-18).
        compose.onAllNodesWithText("Actualiza el kilometraje: la última lectura es de hace 4 meses").assertCountEquals(2)

        // Item detail: summary of the meter and the next oil change.
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText("Camioneta")
        compose.onNodeWithText("Camioneta").performClick()
        compose.waitForText("45.400 km · actualizado hace 4 meses · ~60 km/día")
        compose.onNodeWithText("Cada 6 meses o 10.000 km", substring = true).assertExists()
        compose.onNodeWithText("24-12-2026", substring = true).assertExists()
        compose.onNodeWithText("faltan ~2.080 km").assertExists()

        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.waitForText("Auto")
        compose.onNodeWithText("Auto").performClick()
        compose.waitForText("45.400 km · actualizado hace 4 meses · ~30 km/día")
        compose.onNodeWithText("10-01-2027", substring = true).assertExists()
    }

    @Test
    fun `create a car with km, update the km and record an oil change with its km`() {
        // Item form with a meter in km.
        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText(text(R.string.items_add))
        compose.onNodeWithText(text(R.string.items_add)).performClick()
        compose.waitForNode(textField(text(R.string.item_form_name)))
        compose.onNode(textField(text(R.string.item_form_name))).performTextInput("Auto")
        compose.onNodeWithText("Vehículos", substring = true).performClick()
        compose.onNodeWithText(text(R.string.item_form_has_meter)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.item_form_meter_km)).assertIsSelected()
        compose.onNodeWithText(text(R.string.action_save)).performClick()

        // "Actualizar km" from the new item's detail.
        compose.waitForText(text(R.string.meter_no_readings))
        compose.onNodeWithText("Actualizar km").performClick()
        compose.waitForNode(textField("Kilometraje"))
        compose.onNode(textField("Kilometraje")).performTextInput("45400")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.waitForText("45.400 km · actualizado hoy")

        // An oil change with its km: lower than the reading only warns.
        compose.onNodeWithText(text(R.string.action_record)).performClick()
        compose.waitForNode(textField(text(R.string.entry_field_task)))
        compose.onNode(textField(text(R.string.entry_field_task))).performTextInput("Cambio de aceite")
        compose.onNode(textField("Kilometraje")).performScrollTo().performTextInput("45000")
        compose.waitForText("Es menor que la lectura del 19-11-2026 (45.400 km)")
        compose.onNode(textField("Kilometraje")).performTextReplacement("45500")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Es menor", substring = true).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.waitForText("45.500 km · actualizado hoy")

        val carId = runBlocking { items.getAll().single().id }
        runBlocking {
            val values = readings.getByItem(carId).map { it.value to (it.entryId != null) }
            assertEquals(listOf(45_400L to false, 45_500L to true), values)
        }

        // The readings list deletes the one taken by hand.
        compose.onNodeWithText(text(R.string.meter_readings)).performClick()
        compose.waitForText("19-11-2026 · Cambio de aceite")
        compose.onNodeWithText("19-11-2026 · ${text(R.string.meter_reading_manual)}").assertExists()
        compose.onNodeWithContentDescription(text(R.string.meter_reading_delete)).performClick()
        compose.waitForText("¿Eliminar la lectura de 45.400 km del 19-11-2026?")
        compose.onNode(hasText(text(R.string.action_delete)) and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(10_000) { runBlocking { readings.getByItem(carId).size == 1 } }
    }
}
