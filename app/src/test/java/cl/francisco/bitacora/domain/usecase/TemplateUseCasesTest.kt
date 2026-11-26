package cl.francisco.bitacora.domain.usecase

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.core.templates.TemplateCatalog
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.StartingQuestion
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Templates and "Punto de partida" (RF-02, SPEC §13). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class TemplateUseCasesTest {

    private lateinit var app: TestApp
    private lateinit var catalog: TemplateCatalog

    @Before
    fun setUp() {
        app = TestApp()
        catalog = TemplateCatalog(app.context)
    }

    @After
    fun tearDown() = app.close()

    private fun template(id: String): ItemTemplate = requireNotNull(catalog.find(id))

    private suspend fun draft(
        template: ItemTemplate,
        answers: List<StartingPointAnswer> = emptyList(),
        currentMeter: Long? = null,
        name: String = template.name,
    ) = StartingPointDraft(
        template = template,
        name = name,
        categoryId = app.categoryId(template.categoryName),
        answers = answers,
        currentMeter = currentMeter,
        initialEntryDetail = catalog.initialEntryDetail,
    )

    @Test
    fun `the catalog has the templates of SPEC 13`() = runTest {
        val names = catalog.templates.map { it.name }
        assertEquals(
            listOf(
                "Filtro de ducha", "Calefont o caldera", "Extintor", "Aire acondicionado", "Auto",
                "Dentista", "Médico general", "Oftalmólogo", "Mascota", "Documento con vencimiento",
            ),
            names,
        )
        val car = template(TemplateCatalog.CAR)
        assertEquals("km", car.meterUnit)
        assertEquals("Vehículos", car.categoryName)
        assertEquals(
            listOf("Cambio de aceite y filtro", "Revisión técnica", "Permiso de circulación y SOAP", "Rotación de neumáticos"),
            car.tasks.map { it.name },
        )
        assertEquals(Recurrence(TimeInterval(6, IntervalUnit.MONTHS), 10_000), car.tasks[0].recurrence)
        assertEquals(Recurrence(meter = 10_000), car.tasks[3].recurrence)
        assertEquals(listOf(14, 30, 30, 7), car.tasks.map { it.advanceDays })

        val doctor = catalog.templates.first { it.name == "Médico general" }
        // "Consulta" does not repeat: it is created but not asked about.
        assertEquals(listOf("Chequeo preventivo"), doctor.askedTasks.map { it.name })
        val document = catalog.templates.first { it.question == StartingQuestion.EXPIRY }
        assertEquals("Documentos y trámites", document.categoryName)
        assertEquals(60, document.tasks.single().advanceDays)
        // Every seeded category a template uses exists.
        catalog.templates.forEach { t -> assertTrue(t.categoryName, app.categories.findByName(t.categoryName) != null) }
    }

    @Test
    fun `the Auto template with the oil on 10-07-2026 at 45400 km reminds on 10-01-2027`() = runTest {
        val car = template(TemplateCatalog.CAR)
        val result = app.createFromTemplate(
            draft(
                car,
                answers = listOf(
                    StartingPointAnswer("Cambio de aceite y filtro", d("10-07-2026"), 45_400),
                    StartingPointAnswer("Rotación de neumáticos", d("01-03-2026"), 40_000),
                    // Unanswered: created, without entries.
                    StartingPointAnswer("Revisión técnica"),
                ),
            ),
        ) as CreateFromTemplateResult.Created
        assertTrue(result.reminds)

        val item = requireNotNull(app.items.get(result.itemId))
        assertEquals("Auto", item.name)
        assertEquals("🚗", item.emoji)
        assertEquals("km", item.meterUnit)
        val tasks = app.tasks.getByItem(item.id).associateBy { it.name }
        assertEquals(4, tasks.size)
        assertEquals(14, tasks.getValue("Cambio de aceite y filtro").advanceDays)

        val oil = tasks.getValue("Cambio de aceite y filtro")
        val oilEntry = app.entries.getByTask(oil.id).single()
        assertEquals("Registro inicial", oilEntry.description)
        assertEquals(45_400L, app.readings.getByEntry(oilEntry.id)?.value)
        val oilReminder = requireNotNull(app.autoReminder(oil))
        assertEquals(d("10-01-2027"), oilReminder.dueDate)
        assertEquals(55_400L, oilReminder.dueMeter)

        val tires = requireNotNull(app.autoReminder(tasks.getValue("Rotación de neumáticos")))
        assertEquals(50_000L, tires.dueMeter)
        assertTrue(app.entries.getByTask(tasks.getValue("Revisión técnica").id).isEmpty())
        assertTrue(app.changes.batches.single().containsAll(setOf(oilReminder.id, tires.id)))
    }

    @Test
    fun `the current meter becomes today's reading`() = runTest {
        val car = template(TemplateCatalog.CAR)
        val created = app.createFromTemplate(draft(car, currentMeter = 49_000, name = "  Auto de Ana ")) as CreateFromTemplateResult.Created
        val reading = app.readings.getByItem(created.itemId).single()
        assertEquals(49_000L, reading.value)
        assertEquals(d("19-11-2026"), reading.date)
        assertNull(reading.entryId)
        assertEquals("Auto de Ana", app.items.get(created.itemId)?.name)
        // Nothing answered: nothing reminds yet.
        assertEquals(false, created.reminds)
    }

    @Test
    fun `a document asks when it expires and creates a manual reminder 60 days ahead`() = runTest {
        val document = catalog.templates.first { it.question == StartingQuestion.EXPIRY }
        val created = app.createFromTemplate(
            draft(document, answers = listOf(StartingPointAnswer("Renovación", d("15-03-2027"))), name = "Pasaporte"),
        ) as CreateFromTemplateResult.Created

        val reminder = app.reminders.getPendingByItem(created.itemId).single()
        assertEquals(ReminderSource.MANUAL, reminder.source)
        assertEquals("Renovación", reminder.title)
        assertEquals(d("15-03-2027"), reminder.dueDate)
        assertEquals(60, reminder.advanceDays)
        assertEquals(0, app.entries.countByItem(created.itemId))
    }

    @Test
    fun `wrong answers create nothing and say which task`() = runTest {
        val car = template(TemplateCatalog.CAR)
        val result = app.createFromTemplate(
            draft(
                car,
                answers = listOf(
                    StartingPointAnswer("Cambio de aceite y filtro", date = null, meter = 45_400),
                    StartingPointAnswer("Revisión técnica", d("20-11-2026")),
                ),
                name = " ",
            ),
        )
        assertEquals(
            CreateFromTemplateResult.Invalid(
                setOf(StartingPointError.NAME_REQUIRED, StartingPointError.METER_WITHOUT_DATE, StartingPointError.FUTURE_DATE),
                setOf("Cambio de aceite y filtro", "Revisión técnica"),
            ),
            result,
        )
        assertEquals(0, app.count("items"))

        val noCategory = draft(car).copy(categoryId = null)
        assertEquals(CreateFromTemplateResult.Invalid(setOf(StartingPointError.CATEGORY_REQUIRED)), app.createFromTemplate(noCategory))
        assertEquals(
            CreateFromTemplateResult.Invalid(setOf(StartingPointError.CATEGORY_REQUIRED)),
            app.createFromTemplate(draft(car).copy(categoryId = 999)),
        )
        assertEquals(0, app.count("items"))
    }
}
