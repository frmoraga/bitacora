package cl.francisco.bitacora.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ObserveHistory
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

/** History tab (RF-21, RF-22). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class HistoryViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp

    @Before
    fun setUp() = runTest {
        app = TestApp()
        val doctor = app.newItem("Médico general", "Salud")
        val dentist = app.newItem("Dentista", "Salud")
        val car = app.newItem("Auto", "Vehículos")
        app.saveEntry(EntryDraft(itemId = doctor.id, taskName = "Consulta", date = d("02-10-2026")))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("05-11-2026")))
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Cambio de aceite", date = d("10-11-2026")))
    }

    @After
    fun tearDown() = app.close()

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) =
        HistoryViewModel(handle, ObserveHistory(app.entries), app.categories)

    private fun HistoryUiState.tasks() = months.flatMap { it.entries }.map { it.taskName }

    @Test
    fun `shows every entry by month and searches without accents`() = runTest {
        val vm = viewModel()
        val state = vm.uiState.first { !it.loading && it.months.isNotEmpty() }
        assertEquals(listOf("Cambio de aceite", "Control", "Consulta"), state.tasks())
        assertEquals(2, state.months.size)
        assertFalse(state.isFiltered)

        vm.onQueryChange("medico")
        val found = vm.uiState.first { it.query == "medico" && it.months.size == 1 }
        assertEquals(listOf("Consulta"), found.tasks())
        assertTrue(found.isFiltered)
    }

    @Test
    fun `the category chips show the categories with entries, plus the chosen one`() = runTest {
        val vm = viewModel()
        assertEquals(listOf("Vehículos", "Salud"), vm.uiState.first { it.months.isNotEmpty() }.categories.map { it.name })

        vm.onQueryChange("medico")
        assertEquals(listOf("Salud"), vm.uiState.first { it.query == "medico" && it.months.size == 1 }.categories.map { it.name })
        val pets = app.categoryId("Mascotas")
        vm.onCategoryFilterChange(pets)
        assertEquals(listOf("Salud", "Mascotas"), vm.uiState.first { it.categoryFilter == pets }.categories.map { it.name })
    }

    @Test
    fun `filters by category and then by item, and the item filter goes with its category`() = runTest {
        val vm = viewModel()
        vm.uiState.first { it.months.isNotEmpty() }
        val health = app.categoryId("Salud")

        vm.onCategoryFilterChange(health)
        val byCategory = vm.uiState.first { it.categoryFilter == health }
        assertEquals(listOf("Control", "Consulta"), byCategory.tasks())
        assertEquals(listOf("Dentista", "Médico general"), byCategory.items.map { it.name })

        val dentistId = byCategory.items.first().itemId
        vm.onItemFilterChange(dentistId)
        assertEquals(listOf("Control"), vm.uiState.first { it.itemFilter == dentistId }.tasks())

        vm.onCategoryFilterChange(null)
        val all = vm.uiState.first { it.categoryFilter == null }
        assertNull(all.itemFilter)
        assertEquals(3, all.tasks().size)
    }

    @Test
    fun `the search and filters survive process death`() = runTest {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        vm.uiState.first { it.months.isNotEmpty() }
        vm.onQueryChange("control")
        vm.uiState.first { it.query == "control" }

        val restored = viewModel(handle.afterProcessDeath())
        assertEquals(listOf("Control"), restored.uiState.first { it.query == "control" && it.months.isNotEmpty() }.tasks())
    }
}
