package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.ItemSpending
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth

/** Global history, search and spending (RF-21 to RF-23). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class HistoryUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var observeHistory: ObserveHistory

    @Before
    fun setUp() {
        app = TestApp()
        observeHistory = ObserveHistory(app.entries)
    }

    @After
    fun tearDown() = app.close()

    private suspend fun seed() {
        val doctor = app.newItem("Médico general", "Salud")
        val car = app.newItem("Auto", "Vehículos")
        val shower = app.newItem("Filtro de ducha")
        app.saveEntry(EntryDraft(itemId = doctor.id, taskName = "Consulta", date = d("02-10-2026"), outcome = "Exámenes normales"))
        app.saveEntry(
            EntryDraft(
                itemId = car.id,
                taskName = "Cambio de aceite",
                date = d("10-11-2026"),
                description = "Aceite 5W-30\nFiltro original",
                place = "Lubricentro Ñuñoa",
                costClp = 42_990,
                newAttachments = listOf(PendingAttachment("b.jpg", "Boleta.jpg", Attachment.MIME_JPEG, 10)),
            ),
        )
        app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Cambio de filtro", date = d("15-11-2026")))
        app.items.update(shower.copy(archived = true))
    }

    @Test
    fun `everything newest first, archived items included, with names and attachments`() = runTest {
        seed()
        val all = observeHistory("").first()
        assertEquals(listOf("Cambio de filtro", "Cambio de aceite", "Consulta"), all.map { it.taskName })
        val oil = all[1]
        assertEquals("Auto", oil.itemName)
        // No emoji of its own: the category's.
        assertEquals("🚗", oil.emoji)
        assertEquals(1, oil.attachmentCount)
        assertEquals("Aceite 5W-30", oil.summary)
        assertEquals("Exámenes normales", all[2].summary)
        assertNull(all[0].summary)
    }

    @Test
    fun `search ignores case and accents on item, task, detail, outcome and place`() = runTest {
        seed()
        suspend fun found(query: String) = observeHistory(query).first().map { it.taskName }
        assertEquals(listOf("Consulta"), found("medico"))
        assertEquals(listOf("Consulta"), found("MÉDICO"))
        assertEquals(listOf("Cambio de filtro", "Cambio de aceite"), found("cambio"))
        assertEquals(listOf("Cambio de aceite"), found("5w-30"))
        assertEquals(listOf("Consulta"), found("examenes"))
        assertEquals(listOf("Cambio de aceite"), found("nunoa"))
        assertEquals(emptyList<String>(), found("dentista"))
        // LIKE wildcards are plain text.
        assertEquals(emptyList<String>(), found("%"))
    }

    @Test
    fun `months keep the order and filters apply by category and item`() = runTest {
        seed()
        val all = observeHistory("").first()
        val months = ObserveHistory.months(all, categoryId = null, itemId = null)
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 10)), months.map { it.month })
        assertEquals(2, months.first().entries.size)

        val health = app.categoryId("Salud")
        assertEquals(listOf("Consulta"), ObserveHistory.months(all, health, null).flatMap { it.entries }.map { it.taskName })
        val carId = all.first { it.itemName == "Auto" }.entry.itemId
        assertEquals(listOf("Cambio de aceite"), ObserveHistory.months(all, null, carId).flatMap { it.entries }.map { it.taskName })
        assertTrue(ObserveHistory.months(all, health, carId).isEmpty())
    }

    @Test
    fun `spending counts this calendar year and everything, and hides without costs`() = runTest {
        val car = app.newItem("Auto", "Vehículos")
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Cambio de aceite", date = d("10-11-2026"), costClp = 42_990))
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Cambio de aceite", date = d("10-05-2026"), costClp = 44_010))
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Revisión técnica", date = d("20-12-2025"), costClp = 225_000))
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Lavado", date = d("01-11-2026")))

        assertEquals(ItemSpending(thisYear = 87_000, total = 312_000), app.observeItemDetail(car.id).first()?.spending)

        val shower = app.newItem("Filtro de ducha")
        app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Cambio de filtro", date = d("10-11-2026"), costClp = 0))
        assertNull(app.observeItemDetail(shower.id).first()?.spending)
    }
}
