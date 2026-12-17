package cl.francisco.bitacora.feature.templates

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.core.templates.CategoryCatalog
import cl.francisco.bitacora.core.templates.TemplateCatalog
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.StartingPointError
import cl.francisco.bitacora.navigation.StartingPointDestination
import cl.francisco.bitacora.navigation.TemplatePickerDestination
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

/** "Nuevo elemento" and "Punto de partida" (RF-02). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class TemplateViewModelsTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var catalog: TemplateCatalog

    @Before
    fun setUp() {
        app = TestApp()
        catalog = TemplateCatalog(app.context, CategoryCatalog(app.context))
    }

    @After
    fun tearDown() = app.close()

    private fun startingPoint(handle: SavedStateHandle) =
        StartingPointViewModel(handle, catalog, app.categories, app.createFromTemplate, app.permissionRequester, app.time, app.settings)

    @Test
    fun `Cambiar changes the repetition and the notice of a task before creating it`() = runTest {
        val handle = SavedStateHandle(route = StartingPointDestination("air_conditioner"))
        val vm = startingPoint(handle)
        vm.uiState.first { it.fields != null }
        vm.onIntervalValueChange("Limpieza de filtros", "8")
        vm.onAdvanceDaysChange("Limpieza de filtros", 14)

        val changed = vm.uiState.first { it.fields?.changes?.isNotEmpty() == true }
        val cleaning = changed.template!!.tasks.first { it.name == "Limpieza de filtros" }
        assertEquals(Recurrence(TimeInterval(8, IntervalUnit.MONTHS)), cleaning.recurrence)
        assertTrue(changed.hasChanges)
        // The changes are part of the draft.
        val restored = startingPoint(handle.afterProcessDeath()).uiState.first { it.fields != null }
        assertEquals("8", restored.fields!!.changes.getValue("Limpieza de filtros").intervalValue)

        vm.onSave()
        val created = requireNotNull(vm.uiState.first { it.createdItemId != null }.createdItemId)
        val task = requireNotNull(app.tasks.findByName(created, "Limpieza de filtros"))
        assertEquals(Recurrence(TimeInterval(8, IntervalUnit.MONTHS)), task.recurrence)
        assertEquals(14, task.advanceDays)
        // The other task keeps the template's values.
        val maintenance = requireNotNull(app.tasks.findByName(created, "Mantención técnica"))
        assertEquals(Recurrence(TimeInterval(12, IntervalUnit.MONTHS)), maintenance.recurrence)
    }

    @Test
    fun `a changed repetition left empty marks that task`() = runTest {
        val vm = startingPoint(carHandle())
        vm.uiState.first { it.fields != null }
        vm.onIntervalValueChange("Cambio de aceite y filtro", "")
        vm.onMeterIntervalChange("Cambio de aceite y filtro", "15.000")
        vm.onSave()
        val invalid = vm.uiState.first { it.errors.isNotEmpty() }
        assertEquals(setOf(StartingPointError.INVALID_REPETITION), invalid.errors)
        assertEquals(setOf("Cambio de aceite y filtro"), invalid.wrongRepetitions)
        assertTrue(invalid.wrongTasks.isEmpty())

        vm.onIntervalValueChange("Cambio de aceite y filtro", "12")
        assertTrue(vm.uiState.first { it.wrongRepetitions.isEmpty() }.errors.isEmpty())
        vm.onSave()
        val created = requireNotNull(vm.uiState.first { it.createdItemId != null }.createdItemId)
        val oil = requireNotNull(app.tasks.findByName(created, "Cambio de aceite y filtro"))
        assertEquals(Recurrence(TimeInterval(12, IntervalUnit.MONTHS), 15_000), oil.recurrence)
        assertEquals(14, oil.advanceDays)
    }

    private fun carHandle() = SavedStateHandle(route = StartingPointDestination(TemplateCatalog.CAR))

    @Test
    fun `templates come grouped by category with the category emoji`() = runTest {
        val vm = TemplatePickerViewModel(SavedStateHandle(route = TemplatePickerDestination(categoryId = 7)), catalog, app.categories)
        val state = vm.uiState.first { it.groups.isNotEmpty() }
        assertEquals(
            listOf(
                "Hogar", "Vehículos", "Salud", "Mascotas", "Documentos y trámites", "Pagos y suscripciones",
                "Tecnología", "Jardín y plantas", "Cuidado personal", "Deporte",
            ),
            state.groups.map { it.categoryName },
        )
        assertEquals("🚗", state.groups[1].categoryEmoji)
        assertEquals(listOf("Auto", "Moto", "Bicicleta"), state.groups[1].templates.map { it.name })
        assertEquals(7L, state.categoryId)
    }

    @Test
    fun `the search finds templates by name, category or task, without accents`() = runTest {
        val vm = TemplatePickerViewModel(SavedStateHandle(route = TemplatePickerDestination()), catalog, app.categories)
        vm.uiState.first { it.groups.isNotEmpty() }

        vm.onQueryChange("aceite")
        assertEquals(listOf("Auto", "Moto"), vm.uiState.first { it.query == "aceite" }.groups.flatMap { it.templates }.map { it.name })
        vm.onQueryChange("JARDIN")
        val garden = vm.uiState.first { it.query == "JARDIN" }.groups
        assertEquals(listOf("Jardín y plantas"), garden.map { it.categoryName })
        assertEquals(5, garden.single().templates.size)
        vm.onQueryChange("pasaporte")
        assertEquals(listOf("Pasaporte"), vm.uiState.first { it.query == "pasaporte" }.groups.flatMap { it.templates }.map { it.name })
        vm.onQueryChange("submarino")
        assertTrue(vm.uiState.first { it.query == "submarino" }.groups.isEmpty())
    }

    @Test
    fun `a template whose category is missing offers it as new and creates it on save`() = runTest {
        app.categories.delete(app.categoryId("Jardín y plantas"))
        val vm = startingPoint(SavedStateHandle(route = StartingPointDestination("lawn")))
        val state = vm.uiState.first { it.fields != null }
        assertEquals("Jardín y plantas", state.missingCategory?.name)
        assertNull(state.fields?.categoryId)
        assertTrue(requireNotNull(state.fields).newCategory)

        // Another category, and back to the new one.
        vm.onCategoryChange(app.categoryId("Hogar"))
        assertFalse(requireNotNull(vm.uiState.first { it.fields?.categoryId != null }.fields).newCategory)
        vm.onNewCategoryChoose()
        vm.uiState.first { it.fields?.newCategory == true }

        vm.onSave()
        val itemId = requireNotNull(vm.uiState.first { it.createdItemId != null }.createdItemId)
        val garden = requireNotNull(app.categories.findByName("jardin y plantas"))
        assertEquals(garden.id, requireNotNull(app.items.get(itemId)).categoryId)
        assertNull(vm.uiState.first { it.missingCategory == null }.missingCategory)
    }

    @Test
    fun `the starting point opens with the template's name and category`() = runTest {
        val state = startingPoint(carHandle()).uiState.first { !it.loading && it.fields != null }
        assertEquals("Auto", state.template?.name)
        assertEquals("Auto", state.fields?.name)
        assertEquals(app.categoryId("Vehículos"), state.fields?.categoryId)
        assertFalse(state.hasChanges)
    }

    @Test
    fun `answers create the item, its entries and its reminders, then ask for the permission`() = runTest {
        val vm = startingPoint(carHandle())
        vm.uiState.first { it.fields != null }
        vm.onDateChange("Cambio de aceite y filtro", d("10-07-2026"))
        vm.onMeterChange("Cambio de aceite y filtro", "45.400")
        vm.onSave()

        val created = requireNotNull(vm.uiState.first { it.createdItemId != null }.createdItemId)
        val oil = requireNotNull(app.tasks.findByName(created, "Cambio de aceite y filtro"))
        assertEquals(d("10-01-2027"), app.autoReminder(oil)?.dueDate)
        assertEquals(1, app.permissionRequester.requests)
    }

    @Test
    fun `km without a date marks that task, and fixing it clears the mark`() = runTest {
        val vm = startingPoint(carHandle())
        vm.uiState.first { it.fields != null }
        vm.onMeterChange("Rotación de neumáticos", "40000")
        vm.onSave()
        val invalid = vm.uiState.first { it.errors.isNotEmpty() }
        assertEquals(setOf(StartingPointError.METER_WITHOUT_DATE), invalid.errors)
        assertEquals(setOf("Rotación de neumáticos"), invalid.wrongTasks)

        vm.onDateChange("Rotación de neumáticos", d("01-03-2026"))
        assertTrue(vm.uiState.first { it.fields?.dates?.isNotEmpty() == true }.wrongTasks.isEmpty())
        vm.onDateChange("Rotación de neumáticos", null)
        assertTrue(vm.uiState.first { it.fields?.dates?.isEmpty() == true }.fields!!.dates.isEmpty())
    }

    @Test
    fun `the answers survive process death`() = runTest {
        val handle = carHandle()
        val vm = startingPoint(handle)
        vm.uiState.first { it.fields != null }
        vm.onNameChange("Auto de Ana")
        vm.onDateChange("Revisión técnica", d("15-03-2026"))
        vm.uiState.first { it.fields?.name == "Auto de Ana" }

        val restored = startingPoint(handle.afterProcessDeath()).uiState.first { it.fields != null }
        assertEquals("Auto de Ana", restored.fields?.name)
        assertEquals(d("15-03-2026"), restored.fields?.date("Revisión técnica"))
        assertTrue(restored.hasChanges)
    }

    @Test
    fun `an unknown template says so`() = runTest {
        val state = startingPoint(SavedStateHandle(route = StartingPointDestination("nada"))).uiState.first { !it.loading }
        assertNull(state.template)
        assertNull(state.fields)
    }
}
