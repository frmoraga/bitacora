package cl.francisco.bitacora.feature.items

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.ItemDeletionSummary
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ItemError
import cl.francisco.bitacora.domain.usecase.MeterReadingDraft
import cl.francisco.bitacora.domain.usecase.ObserveItemDetail
import cl.francisco.bitacora.domain.usecase.ObserveItemList
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.navigation.ItemDetailDestination
import cl.francisco.bitacora.navigation.ItemFormDestination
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

@RunWith(AndroidJUnit4::class)
class ItemViewModelsTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() = app.close()

    private fun itemsViewModel() = ItemsViewModel(
        SavedStateHandle(),
        ObserveItemList(app.items, app.categories, app.entries),
        app.time,
    )

    private fun formViewModel(handle: SavedStateHandle) =
        ItemFormViewModel(handle, app.categories, app.items, app.readings, app.saveItem)

    private fun detailViewModel(itemId: Long) = ItemDetailViewModel(
        SavedStateHandle(route = ItemDetailDestination(itemId)),
        app.observeItemDetail,
        app.setItemArchived,
        app.deleteItem,
        app.deleteMeterReading,
        app.time,
        app.saveEntry,
        app.deleteEntry,
        app.permissionRequester,
    )

    @Test
    fun `Lo hice hoy records today, moves the next date and can be undone`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val change = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = change.id, date = d("10-05-2026")))
        val vm = detailViewModel(shower.id)
        vm.uiState.first { it.detail?.tasks?.singleOrNull()?.autoReminder != null }

        vm.onDoneToday(change.id)
        val quick = requireNotNull(vm.uiState.first { it.quickEntry != null }.quickEntry)
        assertEquals("Cambio de filtro", quick.taskName)
        val done = vm.uiState.first { it.detail?.tasks?.single()?.lastEntry?.date == d("19-11-2026") }
        assertEquals(d("19-05-2027"), done.detail!!.tasks.single().autoReminder!!.due.date)
        assertEquals(1, app.permissionRequester.requests)

        // A second tap the same day adds nothing.
        vm.onDoneToday(change.id)
        assertEquals(2, app.entries.countByTask(change.id))

        vm.onUndoQuickEntry(quick.entryId)
        val undone = vm.uiState.first { it.detail?.tasks?.single()?.lastEntry?.date == d("10-05-2026") }
        assertNull(undone.quickEntry)
        assertEquals(d("10-11-2026"), undone.detail!!.tasks.single().autoReminder!!.due.date)
        assertEquals(1, app.entries.countByTask(change.id))
    }

    @Test
    fun `the undo message goes away once shown`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val change = app.newTask(shower, "Cambio de filtro", Recurrence(TimeInterval(6, IntervalUnit.MONTHS)))
        val vm = detailViewModel(shower.id)
        vm.uiState.first { it.detail != null }

        vm.onDoneToday(change.id)
        vm.uiState.first { it.quickEntry != null }
        vm.onQuickEntryShown()
        assertNull(vm.uiState.first { it.quickEntry == null }.quickEntry)
        assertEquals(1, app.entries.countByTask(change.id))
    }

    @Test
    fun `the list groups by category, searches without accents and hides archived items`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        app.newItem("Médico general", "Salud")
        val old = app.newItem("Kinesiólogo", "Salud")
        app.items.update(old.copy(archived = true))
        app.saveEntry(EntryDraft(itemId = shower.id, taskName = "Cambio de filtro", date = d("19-07-2026")))
        val vm = itemsViewModel()

        val state = vm.uiState.first { !it.loading }
        assertTrue(state.hasItems)
        assertEquals(listOf("Hogar", "Salud"), state.sections.map { it.category.name })
        assertEquals("Cambio de filtro", state.sections.first().items.single().lastActivity?.taskName)

        vm.onQueryChange("medico")
        assertEquals(listOf("Médico general"), vm.uiState.first { it.query == "medico" }.sections.flatMap { it.items }.map { it.item.name })

        vm.onQueryChange("")
        vm.onShowArchivedChange(true)
        val withArchived = vm.uiState.first { it.showArchived && it.query.isEmpty() }
        assertEquals(3, withArchived.sections.sumOf { it.items.size })

        vm.onCategoryFilterChange(app.categoryId("Hogar"))
        assertEquals(listOf("Filtro de ducha"), vm.uiState.first { it.categoryFilter != null }.sections.flatMap { it.items }.map { it.item.name })
    }

    @Test
    fun `the category chips show the categories with items in view, plus the chosen one`() = runTest {
        app.newItem("Filtro de ducha")
        val bike = app.newItem("Bicicleta", "Vehículos")
        app.items.update(bike.copy(archived = true))
        val vm = itemsViewModel()
        assertEquals(listOf("Hogar"), vm.uiState.first { !it.loading }.categories.map { it.name })

        vm.onShowArchivedChange(true)
        assertEquals(listOf("Hogar", "Vehículos"), vm.uiState.first { it.showArchived }.categories.map { it.name })
        vm.onShowArchivedChange(false)
        val pets = app.categoryId("Mascotas")
        vm.onCategoryFilterChange(pets)
        assertEquals(
            listOf("Hogar", "Mascotas"),
            vm.uiState.first { it.categoryFilter == pets && !it.showArchived }.categories.map { it.name },
        )
    }

    @Test
    fun `a new item needs a name and a category, then saves`() = runTest {
        val vm = formViewModel(SavedStateHandle(route = ItemFormDestination()))
        vm.uiState.first { !it.loading && it.categories.isNotEmpty() }
        vm.onSave()
        assertEquals(
            setOf(ItemError.NAME_REQUIRED, ItemError.CATEGORY_REQUIRED),
            vm.uiState.first { it.errors.isNotEmpty() }.errors,
        )

        vm.onNameChange("Filtro de ducha")
        vm.onCategoryChange(app.categoryId("Hogar"))
        vm.onSave()

        val saved = requireNotNull(vm.uiState.first { it.saved != null }.saved)
        assertTrue(saved.created)
        val item = requireNotNull(app.items.get(saved.itemId))
        assertEquals("Filtro de ducha", item.name)
        assertNull(item.emoji)
    }

    @Test
    fun `a new item from a category filter starts with that category`() = runTest {
        val health = app.categoryId("Salud")
        val vm = formViewModel(SavedStateHandle(route = ItemFormDestination(categoryId = health)))
        assertEquals(health, vm.uiState.first { !it.loading }.fields.categoryId)
    }

    @Test
    fun `names longer than 60 characters are cut`() = runTest {
        val vm = formViewModel(SavedStateHandle(route = ItemFormDestination()))
        vm.uiState.first { !it.loading }
        vm.onNameChange("a".repeat(75))
        assertEquals(60, vm.uiState.first { it.fields.name.isNotEmpty() }.fields.name.length)
    }

    @Test
    fun `editing keeps the archived flag and the form survives process death`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        app.items.update(dentist.copy(archived = true))
        val handle = SavedStateHandle(route = ItemFormDestination(itemId = dentist.id))
        val first = formViewModel(handle)
        assertEquals("Dentista", first.uiState.first { !it.loading }.fields.name)
        first.onNotesChange("Dra. Pérez")

        val restored = formViewModel(handle.afterProcessDeath())
        val state = restored.uiState.first { !it.loading }
        assertEquals("Dra. Pérez", state.fields.notes)
        assertTrue(state.hasChanges)
        restored.onSave()
        restored.uiState.first { it.saved != null }

        val saved = requireNotNull(app.items.get(dentist.id))
        assertEquals("Dra. Pérez", saved.notes)
        assertTrue(saved.archived)
    }

    @Test
    fun `detail filters its history by task and archives`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-05-2026")))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Limpieza", date = d("01-06-2026")))
        val vm = detailViewModel(dentist.id)

        val state = vm.uiState.first { it.history.size == 2 }
        assertEquals(listOf("Limpieza", "Control"), state.history.map { it.taskName })
        assertEquals(2, state.historyTasks.size)

        val control = state.historyTasks.first { it.name == "Control" }
        vm.onHistoryFilterChange(control.id)
        assertEquals(listOf("Control"), vm.uiState.first { it.historyFilter == control.id }.history.map { it.taskName })

        vm.onArchivedChange(true)
        assertTrue(vm.uiState.first { it.detail?.item?.archived == true }.detail!!.item.archived)
    }

    @Test
    fun `deleting from the detail shows what goes and then closes`() = runTest {
        val dentist = app.newItem("Dentista", "Salud")
        app.saveEntry(EntryDraft(itemId = dentist.id, taskName = "Control", date = d("01-05-2026")))
        val vm = detailViewModel(dentist.id)
        vm.uiState.first { it.detail != null }

        vm.onDeleteRequest()
        assertEquals(ItemDeletionSummary(entries = 1, attachments = 0), vm.uiState.first { it.deletion != null }.deletion)
        vm.onDeleteConfirm()

        assertTrue(vm.uiState.first { it.closed }.closed)
        assertNull(app.items.get(dentist.id))
        assertFalse(app.count("entries") > 0)
    }

    @Test
    fun `a new item can carry a meter in km, hours or a unit of its own`() = runTest {
        val vm = formViewModel(SavedStateHandle(route = ItemFormDestination(categoryId = app.categoryId("Vehículos"))))
        vm.uiState.first { !it.loading }
        vm.onNameChange("Auto")
        vm.onHasMeterChange(true)
        assertEquals(MeterChoice.KM, vm.uiState.first { it.fields.meter != MeterChoice.NONE }.fields.meter)

        // Another unit must be written, up to 10 characters.
        vm.onMeterChoiceChange(MeterChoice.OTHER)
        vm.onSave()
        assertEquals(setOf(ItemError.METER_UNIT_REQUIRED), vm.uiState.first { it.errors.isNotEmpty() }.errors)
        vm.onMeterOtherChange("kilómetros recorridos")
        assertEquals("kilómetros", vm.uiState.first { it.fields.meterOther.isNotEmpty() }.fields.meterOther)
        assertTrue(vm.uiState.value.errors.isEmpty())

        vm.onMeterChoiceChange(MeterChoice.KM)
        vm.onSave()
        val saved = requireNotNull(vm.uiState.first { it.saved != null }.saved)
        assertEquals("km", app.items.get(saved.itemId)?.meterUnit)
    }

    @Test
    fun `once the item has readings its meter is locked in the form`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-07-2026"), value = 45_400))
        val vm = formViewModel(SavedStateHandle(route = ItemFormDestination(itemId = car.id)))
        val state = vm.uiState.first { !it.loading && it.meterLocked }
        assertEquals(MeterChoice.KM, state.fields.meter)

        vm.onHasMeterChange(false)
        vm.onMeterChoiceChange(MeterChoice.HOURS)
        vm.onNameChange("Auto familiar")
        vm.onSave()
        vm.uiState.first { it.saved != null }
        val saved = requireNotNull(app.items.get(car.id))
        assertEquals("Auto familiar", saved.name)
        assertEquals("km", saved.meterUnit)
    }

    @Test
    fun `an item with another unit loads it back`() = runTest {
        val washer = app.newItem("Lavadora", meterUnit = "lavados")
        val state = formViewModel(SavedStateHandle(route = ItemFormDestination(itemId = washer.id))).uiState.first { !it.loading }
        assertEquals(MeterChoice.OTHER, state.fields.meter)
        assertEquals("lavados", state.fields.meterOther)
        assertFalse(state.meterLocked)
    }

    @Test
    fun `the detail deletes a reading taken by hand after asking, not one of an entry`() = runTest {
        val car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("10-01-2026"), value = 40_000))
        app.saveEntry(EntryDraft(itemId = car.id, taskName = "Cambio de aceite", date = d("10-07-2026"), meterValue = 45_400))
        val vm = detailViewModel(car.id)
        val readings = vm.uiState.first { it.detail?.meter?.readings?.size == 2 }.detail!!.meter!!.readings
        val (fromEntry, byHand) = readings

        vm.onDeleteReadingRequest(fromEntry)
        vm.onDeleteReadingRequest(byHand)
        assertEquals(byHand, vm.uiState.first { it.readingToDelete != null }.readingToDelete)
        vm.onDeleteReadingConfirm()

        val after = vm.uiState.first { it.detail?.meter?.readings?.size == 1 }
        assertNull(after.readingToDelete)
        assertEquals(listOf(45_400L), after.detail!!.meter!!.readings.map { it.value })
    }
}
