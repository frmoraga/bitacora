package cl.francisco.bitacora.feature.meter

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.usecase.MeterReadingDraft
import cl.francisco.bitacora.domain.usecase.MeterReadingError
import cl.francisco.bitacora.navigation.MeterReadingDestination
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

/** "Actualizar km" (RF-16). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class MeterReadingViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var car: Item

    @Before
    fun setUp() = runTest {
        app = TestApp()
        car = app.newItem("Auto", "Vehículos", meterUnit = "km")
    }

    @After
    fun tearDown() = app.close()

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle(route = MeterReadingDestination(car.id))) =
        MeterReadingViewModel(handle, app.items, app.readings, app.saveMeterReading, app.time)

    private suspend fun MeterReadingViewModel.loaded() = uiState.first { !it.loading }

    @Test
    fun `saves today's reading and closes`() = runTest {
        val vm = viewModel()
        val state = vm.loaded()
        assertEquals("Auto", state.itemName)
        assertEquals("km", state.unit)
        assertEquals(d("19-11-2026"), state.fields.date)
        assertNull(state.last)

        vm.onValueChange("45.400")
        vm.onSave()

        assertTrue(vm.uiState.first { it.saved }.saved)
        val reading = app.readings.getByItem(car.id).single()
        assertEquals(45_400L, reading.value)
        assertEquals(d("19-11-2026"), reading.date)
        assertNull(reading.entryId)
    }

    @Test
    fun `the value is required and the last reading is shown as a hint`() = runTest {
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-07-2026"), value = 45_400))
        val vm = viewModel()
        assertEquals(45_400L, vm.uiState.first { it.last != null }.last?.value)

        vm.onSave()
        assertTrue(vm.uiState.first { it.valueMissing }.valueMissing)
        vm.onValueChange("49")
        assertFalse(vm.uiState.first { it.fields.value == "49" }.valueMissing)
    }

    @Test
    fun `a lower value asks first, then saves anyway or goes back to fix it`() = runTest {
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-07-2026"), value = 45_400))
        val vm = viewModel()
        vm.loaded()
        vm.onValueChange("4540")
        vm.onSave()
        assertEquals(45_400L, vm.uiState.first { it.lowerThan != null }.lowerThan?.value)
        assertEquals(1, app.readings.getByItem(car.id).size)

        vm.onFixValue()
        assertNull(vm.uiState.first { it.lowerThan == null }.lowerThan)

        vm.onSave()
        vm.uiState.first { it.lowerThan != null }
        vm.onSaveAnyway()
        vm.uiState.first { it.saved }
        assertEquals(listOf(45_400L, 4_540L), app.readings.getByItem(car.id).map { it.value })
    }

    @Test
    fun `an earlier date can be chosen, never a future one`() = runTest {
        val vm = viewModel()
        vm.loaded()
        vm.onValueChange("40000")
        vm.onDateChange(d("20-11-2026"))
        vm.onSave()
        assertEquals(setOf(MeterReadingError.FUTURE_DATE), vm.uiState.first { it.errors.isNotEmpty() }.errors)

        vm.onDateChange(d("10-01-2026"))
        vm.onSave()
        vm.uiState.first { it.saved }
        assertEquals(d("10-01-2026"), app.readings.getByItem(car.id).single().date)
    }

    @Test
    fun `what was typed survives process death`() = runTest {
        val handle = SavedStateHandle(route = MeterReadingDestination(car.id))
        val vm = viewModel(handle)
        vm.loaded()
        vm.onValueChange("45400")
        vm.onDateChange(d("10-07-2026"))
        vm.uiState.first { it.fields.value == "45400" }

        val restored = viewModel(handle.afterProcessDeath()).loaded()
        assertEquals("45400", restored.fields.value)
        assertEquals(d("10-07-2026"), restored.fields.date)
    }
}
