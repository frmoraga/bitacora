package cl.francisco.bitacora.feature.entries

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.EntryError
import cl.francisco.bitacora.domain.usecase.MeterReadingDraft
import cl.francisco.bitacora.domain.usecase.SaveEntryResult
import cl.francisco.bitacora.navigation.EntryFormDestination
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.afterProcessDeath
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The km of an entry (RF-07, RF-09, RF-10). Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
class EntryFormMeterTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var car: Item
    private lateinit var oil: Task

    @Before
    fun setUp() = runTest {
        app = TestApp()
        car = app.newItem("Auto", "Vehículos", meterUnit = "km")
        oil = app.newTask(car, "Cambio de aceite", Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000), advanceDays = 14)
    }

    @After
    fun tearDown() = app.close()

    private fun viewModel(handle: SavedStateHandle) = EntryFormViewModel(
        savedStateHandle = handle,
        items = app.items,
        categories = app.categories,
        tasks = app.tasks,
        entries = app.entries,
        reminders = app.reminders,
        readings = app.readings,
        attachments = app.attachments,
        storage = app.storage,
        importer = app.importer,
        saveEntry = app.saveEntry,
        permissionRequester = app.permissionRequester,
        appScope = app.appScope,
        time = app.time,
    )

    private suspend fun EntryFormViewModel.loaded() = uiState.first { !it.loading && it.itemName.isNotEmpty() }

    @Test
    fun `the km is saved as the entry's reading and the preview counts from it`() = runTest {
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = car.id, taskId = oil.id)))
        assertEquals("km", vm.loaded().meterUnit)

        vm.onMeterChange("45.400 km")
        val state = vm.uiState.first { it.fields?.meter == "45400" }
        assertEquals(55_400L, state.repeating?.dueMeter)
        assertEquals(d("19-05-2027"), state.repeating?.dueDate)

        vm.onSave()
        vm.uiState.first { it.saved }
        val entry = app.entries.getByTask(oil.id).single()
        assertEquals(45_400L, app.readings.getByEntry(entry.id)?.value)
        assertEquals(55_400L, app.autoReminder(oil)?.dueMeter)
    }

    @Test
    fun `editing loads the km and a lower value than an earlier reading only warns`() = runTest {
        app.saveMeterReading(MeterReadingDraft(itemId = car.id, date = d("01-07-2026"), value = 45_000))
        val saved = app.saveEntry(EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), meterValue = 45_400)) as SaveEntryResult.Saved
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = car.id, entryId = saved.entryId)))
        val loaded = vm.loaded()
        assertEquals("45400", loaded.fields?.meter)
        // Its own reading does not count against it.
        assertNull(loaded.meterWarning)

        vm.onMeterChange("4540")
        assertEquals(45_000L, vm.uiState.first { it.fields?.meter == "4540" }.meterWarning?.value)

        vm.onSave()
        vm.uiState.first { it.saved }
        assertEquals(4_540L, app.readings.getByEntry(saved.entryId)?.value)
    }

    @Test
    fun `clearing the km deletes the reading`() = runTest {
        val saved = app.saveEntry(EntryDraft(itemId = car.id, taskId = oil.id, date = d("10-07-2026"), meterValue = 45_400)) as SaveEntryResult.Saved
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = car.id, entryId = saved.entryId)))
        vm.loaded()
        vm.onMeterChange("")
        vm.onSave()
        vm.uiState.first { it.saved }
        assertNull(app.readings.getByEntry(saved.entryId))
    }

    @Test
    fun `the km survives process death`() = runTest {
        val handle = SavedStateHandle(route = EntryFormDestination(itemId = car.id, taskId = oil.id))
        val vm = viewModel(handle)
        vm.loaded()
        vm.onMeterChange("45400")
        vm.uiState.first { it.fields?.meter == "45400" }

        val restored = viewModel(handle.afterProcessDeath())
        assertEquals("45400", restored.loaded().fields?.meter)
    }

    @Test
    fun `repeat every can be by km only, by time and km, and needs one of them`() = runTest {
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = car.id)))
        vm.loaded()
        vm.onTaskNameChange("Rotación de neumáticos")
        vm.onNextModeChange(NextReminderMode.REPEAT)
        vm.onSave()
        assertEquals(setOf(EntryError.INVALID_RECURRENCE), vm.uiState.first { it.errors.isNotEmpty() }.errors)

        vm.onRepeatMeterChange("10.000")
        vm.onMeterChange("45400")
        vm.onSave()
        vm.uiState.first { it.saved }

        val tires = requireNotNull(app.tasks.findByName(car.id, "Rotación de neumáticos"))
        assertEquals(Recurrence(meter = 10_000), tires.recurrence)
        assertEquals(55_400L, app.autoReminder(tires)?.dueMeter)
        assertNull(app.autoReminder(tires)?.dueDate)
    }

    @Test
    fun `items without a meter never send one`() = runTest {
        val shower = app.newItem("Filtro de ducha")
        val vm = viewModel(SavedStateHandle(route = EntryFormDestination(itemId = shower.id)))
        assertNull(vm.loaded().meterUnit)
        vm.onTaskNameChange("Cambio de filtro")
        vm.onMeterChange("100")
        vm.onSave()
        vm.uiState.first { it.saved }
        assertEquals(emptyList<Any>(), app.readings.getByItem(shower.id))
    }
}
