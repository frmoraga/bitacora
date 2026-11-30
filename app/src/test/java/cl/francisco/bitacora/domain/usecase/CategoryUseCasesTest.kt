package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.testutil.TestApp
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** RF-31: create, rename, change emoji, mark as sensitive, reorder; delete only an empty one. */
@RunWith(AndroidJUnit4::class)
class CategoryUseCasesTest {

    private lateinit var app: TestApp

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() = app.close()

    private suspend fun names() = app.categories.getAll().map { it.name }

    @Test
    fun `a new category goes last, names are unique ignoring case and accents`() = runTest {
        val saved = app.saveCategory(CategoryDraft(name = " Jardín ", emoji = "🌱")) as SaveCategoryResult.Saved
        assertTrue(saved.created)
        assertEquals("Jardín", names().last())
        assertEquals(11, app.categories.get(saved.categoryId)?.sortOrder)

        assertEquals(
            SaveCategoryResult.Invalid(setOf(CategoryError.DUPLICATE_NAME)),
            app.saveCategory(CategoryDraft(name = "JARDIN", emoji = "🌳")),
        )
        assertEquals(
            SaveCategoryResult.Invalid(setOf(CategoryError.NAME_REQUIRED, CategoryError.EMOJI_REQUIRED)),
            app.saveCategory(CategoryDraft(name = "  ", emoji = " ")),
        )
        assertEquals(
            SaveCategoryResult.Invalid(setOf(CategoryError.NAME_TOO_LONG)),
            app.saveCategory(CategoryDraft(name = "x".repeat(31), emoji = "🌱")),
        )
    }

    @Test
    fun `editing renames, changes the emoji and the sensitive mark, and keeps its place`() = runTest {
        val home = requireNotNull(app.categories.findByName("Hogar"))
        app.saveCategory(CategoryDraft(categoryId = home.id, name = "Casa", emoji = "🏡", sensitive = true))
        val edited = requireNotNull(app.categories.get(home.id))
        assertEquals("Casa", edited.name)
        assertEquals("🏡", edited.emoji)
        assertTrue(edited.isSensitive)
        assertEquals(home.sortOrder, edited.sortOrder)
        assertEquals(home.createdAt, edited.createdAt)
        // Its own name is not a duplicate.
        assertTrue(app.saveCategory(CategoryDraft(categoryId = home.id, name = "casa", emoji = "🏡")) is SaveCategoryResult.Saved)
    }

    @Test
    fun `only an empty category can be deleted`() = runTest {
        val vehicles = app.categoryId("Vehículos")
        app.newItem("Auto", "Vehículos")
        val car = app.items.getAll().single()
        app.items.update(car.copy(archived = true))
        assertEquals(DeleteCategoryResult.NotEmpty(1), app.deleteCategory(vehicles))

        app.items.delete(car.id)
        assertEquals(DeleteCategoryResult.Deleted, app.deleteCategory(vehicles))
        assertNull(app.categories.get(vehicles))
        assertEquals(DeleteCategoryResult.NotFound, app.deleteCategory(vehicles))
    }

    @Test
    fun `categories move one place at a time`() = runTest {
        val first = names()
        assertEquals("Hogar", first.first())
        val health = app.categoryId("Salud")

        assertTrue(app.moveCategory(health, up = true))
        assertEquals(listOf("Hogar", "Salud", "Vehículos"), names().take(3))
        assertTrue(app.moveCategory(health, up = true))
        assertEquals("Salud", names().first())
        assertFalse(app.moveCategory(health, up = true))

        val other = app.categoryId("Otros")
        assertFalse(app.moveCategory(other, up = false))
        assertEquals((0 until 11).toList(), app.categories.getAll().map { it.sortOrder })
    }
}
