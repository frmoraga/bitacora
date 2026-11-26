package cl.francisco.bitacora.feature.categories

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.usecase.CategoryError
import cl.francisco.bitacora.navigation.CategoryFormDestination
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.afterProcessDeath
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

/** Categories in Settings (RF-31). */
@RunWith(AndroidJUnit4::class)
class CategoryViewModelsTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() = app.close()

    private fun form(handle: SavedStateHandle) = CategoryFormViewModel(handle, app.categories, app.saveCategory, app.deleteCategory)

    @Test
    fun `the list counts items, archived included, and reorders`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        app.items.update(car.copy(archived = true))
        app.newItem("Moto", "Vehículos")
        val vm = CategoriesViewModel(app.categories, app.items, app.moveCategory)
        val rows = vm.uiState.first { !it.loading }.rows
        assertEquals(2, rows.first { it.category.name == "Vehículos" }.items)
        assertTrue(rows.first { it.category.name == "Salud" }.category.isSensitive)

        vm.onMove(rows.first { it.category.name == "Vehículos" }.category.id, up = true)
        assertEquals("Vehículos", vm.uiState.first { it.rows.first().category.name == "Vehículos" }.rows.first().category.name)
    }

    @Test
    fun `a new category starts with a folder emoji and saves`() = runTest {
        val vm = form(SavedStateHandle(route = CategoryFormDestination()))
        val state = vm.uiState.first { !it.loading }
        assertTrue(state.isNew)
        assertEquals("📁", state.fields.emoji)

        vm.onSave()
        assertEquals(setOf(CategoryError.NAME_REQUIRED), vm.uiState.first { it.errors.isNotEmpty() }.errors)
        vm.onNameChange("Jardín")
        vm.onSensitiveChange(true)
        vm.onSave()
        assertTrue(vm.uiState.first { it.closed }.closed)
        assertTrue(requireNotNull(app.categories.findByName("jardin")).isSensitive)
    }

    @Test
    fun `deleting asks first when empty and explains when it has items`() = runTest {
        val vehicles = app.categoryId("Vehículos")
        app.newItem("Auto", "Vehículos")
        val busy = form(SavedStateHandle(route = CategoryFormDestination(vehicles)))
        busy.uiState.first { !it.loading }
        busy.onDeleteRequest()
        assertEquals(CategoryDeletion.Blocked(1), busy.uiState.first { it.deletion != null }.deletion)
        busy.onDeleteDismiss()

        val other = app.categoryId("Otros")
        val empty = form(SavedStateHandle(route = CategoryFormDestination(other)))
        empty.uiState.first { !it.loading }
        empty.onDeleteRequest()
        assertEquals(CategoryDeletion.Confirm, empty.uiState.first { it.deletion != null }.deletion)
        empty.onDeleteConfirm()
        assertTrue(empty.uiState.first { it.closed }.closed)
        assertNull(app.categories.get(other))
    }

    @Test
    fun `edits survive process death`() = runTest {
        val home = app.categoryId("Hogar")
        val handle = SavedStateHandle(route = CategoryFormDestination(home))
        val vm = form(handle)
        vm.uiState.first { !it.loading }
        vm.onNameChange("Casa")
        vm.uiState.first { it.fields.name == "Casa" }

        val restored = form(handle.afterProcessDeath()).uiState.first { !it.loading }
        assertEquals("Casa", restored.fields.name)
        assertTrue(restored.hasChanges)
        assertFalse(restored.isNew)
    }
}
