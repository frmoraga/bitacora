package cl.francisco.bitacora.feature.entries

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.LastActivity
import cl.francisco.bitacora.domain.usecase.ItemListData
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test

class PickItemCandidatesTest {

    private val home = Category(id = 1, name = "Hogar", emoji = "🏠")
    private val health = Category(id = 2, name = "Salud", emoji = "🩺")
    private val data = ItemListData(
        items = listOf(
            Item(id = 1, categoryId = 1, name = "Filtro de ducha"),
            Item(id = 2, categoryId = 2, name = "Médico general"),
            Item(id = 3, categoryId = 2, name = "Dentista"),
            Item(id = 4, categoryId = 1, name = "Calefont", archived = true),
            Item(id = 5, categoryId = 1, name = "Aire acondicionado"),
        ),
        categories = listOf(home, health),
        lastActivities = mapOf(
            1L to LastActivity(1, 10, "Cambio de filtro", d("01-06-2026")),
            3L to LastActivity(3, 11, "Control", d("01-10-2026")),
        ),
    )

    @Test
    fun `recently used items first, then the rest by name, archived left out`() {
        assertEquals(
            listOf("Dentista", "Filtro de ducha", "Aire acondicionado", "Médico general"),
            PickItemViewModel.candidates(data, "").map { it.item.name },
        )
    }

    @Test
    fun `search ignores accents`() {
        assertEquals(listOf("Médico general"), PickItemViewModel.candidates(data, "medico").map { it.item.name })
    }
}
