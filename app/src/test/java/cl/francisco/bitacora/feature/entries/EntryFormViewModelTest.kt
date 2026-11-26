package cl.francisco.bitacora.feature.entries

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.TaskDraft
import cl.francisco.bitacora.domain.usecase.EntryError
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class EntryFormViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var shower: Item
    private lateinit var filter: Task

    private val sixMonths = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))

    @Before
    fun setUp() = runTest {
        app = TestApp()
        shower = app.newItem("Filtro de ducha")
        filter = app.newTask(shower, "Cambio de filtro")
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

    private fun handleFor(route: EntryFormDestination) = SavedStateHandle(route = route)

    private suspend fun EntryFormViewModel.loaded() = uiState.first { !it.loading && it.itemName.isNotEmpty() }

    @Test
    fun `a new entry starts today with the chosen task`() = runTest {
        val state = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id))).loaded()
        val fields = requireNotNull(state.fields)
        assertTrue(state.isNew)
        assertEquals("Cambio de filtro", fields.taskName)
        assertEquals(d("19-11-2026"), fields.date)
        assertEquals("Filtro de ducha", state.itemName)
        assertFalse(state.hasChanges)
        assertFalse(state.createsTask)
    }

    @Test
    fun `typing a new task name says it will be created and suggests existing ones`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id)))
        assertEquals(listOf("Cambio de filtro"), vm.loaded().taskSuggestions)

        vm.onTaskNameChange("Limpieza")
        val state = vm.uiState.first { it.fields?.taskName == "Limpieza" }
        assertTrue(state.createsTask)
        assertTrue(state.hasChanges)

        vm.onTaskNameChange("cambio")
        assertEquals(listOf("Cambio de filtro"), vm.uiState.first { it.fields?.taskName == "cambio" }.taskSuggestions)
    }

    @Test
    fun `same as last time copies place and cost of the task's last entry`() = runTest {
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = filter.id, date = d("01-05-2026"), place = "Ferretería", costClp = 12_990))
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))
        val last = requireNotNull(vm.uiState.first { it.sameAsLast != null }.sameAsLast)
        assertEquals("Ferretería", last.place)

        vm.onSameAsLast()

        val state = vm.uiState.first { it.fields?.place == "Ferretería" }
        assertEquals("12990", state.fields?.cost)
        assertNull(state.sameAsLast)
    }

    @Test
    fun `saving creates the entry and closes`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))
        vm.loaded()
        vm.onDescriptionChange("Marca Aqua")
        vm.onCostChange("$12.990")
        vm.onSave()

        val state = vm.uiState.first { it.saved }
        assertFalse(state.hasChanges)
        val entry = app.entries.getByTask(filter.id).single()
        assertEquals("Marca Aqua", entry.description)
        assertEquals(12_990L, entry.costClp)
        assertEquals(d("19-11-2026"), entry.date)
    }

    @Test
    fun `validation errors are shown and cleared when the field changes`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id)))
        vm.loaded()
        vm.onDateChange(d("20-11-2026"))
        vm.onSave()

        val errors = vm.uiState.first { it.errors.isNotEmpty() }.errors
        assertEquals(setOf(EntryError.TASK_REQUIRED, EntryError.FUTURE_DATE), errors)

        vm.onTaskNameChange("Cambio de filtro")
        assertEquals(setOf(EntryError.FUTURE_DATE), vm.uiState.first { EntryError.TASK_REQUIRED !in it.errors }.errors)
        assertEquals(0, app.count("entries"))
    }

    @Test
    fun `editing loads the entry and saves the changes`() = runTest {
        val saved = app.saveEntry(
            EntryDraft(itemId = shower.id, taskId = filter.id, date = d("01-05-2026"), outcome = "Sin goteras", costClp = 5_000),
        ) as SaveEntryResult.Saved
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, entryId = saved.entryId)))
        val fields = requireNotNull(vm.loaded().fields)
        assertFalse(vm.uiState.value.isNew)
        assertEquals("Cambio de filtro", fields.taskName)
        assertEquals(d("01-05-2026"), fields.date)
        assertEquals("Sin goteras", fields.outcome)
        assertEquals("5000", fields.cost)

        vm.onOutcomeChange("Gotea un poco")
        vm.onSave()
        vm.uiState.first { it.saved }

        assertEquals("Gotea un poco", app.entries.get(saved.entryId)?.outcome)
        assertEquals(1, app.count("entries"))
        // An entry that leaves no reminder does not ask for the permission.
        assertEquals(0, app.permissionRequester.requests)
    }

    @Test
    fun `the draft survives process death without reloading from the database`() = runTest {
        val handle = handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id))
        val first = viewModel(handle)
        first.loaded()
        first.onDescriptionChange("Escrito antes de morir")
        first.onCostChange("4500")

        val restored = viewModel(handle.afterProcessDeath()).loaded()

        assertEquals("Escrito antes de morir", restored.fields?.description)
        assertEquals("4500", restored.fields?.cost)
        assertTrue(restored.hasChanges)
    }

    @Test
    fun `cost keeps only digits, nine at most`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id)))
        vm.loaded()
        vm.onCostChange("1.234.567.890.123")
        assertEquals("123456789", vm.uiState.first { it.fields?.cost?.isNotEmpty() == true }.fields?.cost)
    }

    @Test
    fun `a repeating task shows when it will be reminded`() = runTest {
        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = sixMonths))
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))

        val preview = requireNotNull(vm.uiState.first { it.repeating != null }.repeating)
        assertEquals(d("19-05-2027"), preview.dueDate)

        vm.onDateChange(d("01-11-2026"))
        assertEquals(d("01-05-2027"), vm.uiState.first { it.fields?.date == d("01-11-2026") }.repeating?.dueDate)
    }

    @Test
    fun `the preview counts from a later entry when there is one`() = runTest {
        app.saveTask(TaskDraft(taskId = filter.id, itemId = shower.id, name = filter.name, recurrence = sixMonths))
        app.saveEntry(EntryDraft(itemId = shower.id, taskId = filter.id, date = d("01-11-2026")))
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))
        vm.loaded()

        vm.onDateChange(d("01-06-2026"))

        assertEquals(d("01-05-2027"), vm.uiState.first { it.fields?.date == d("01-06-2026") }.repeating?.dueDate)
    }

    @Test
    fun `repeat every turns the task into a repeating one`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))
        assertNull(vm.loaded().repeating)

        vm.onNextModeChange(NextReminderMode.REPEAT)
        vm.onRepeatValueChange("6")
        vm.onSave()
        vm.uiState.first { it.saved }

        assertEquals(sixMonths, app.tasks.get(filter.id)?.recurrence)
        assertEquals(d("19-05-2027"), app.autoReminder(filter)?.dueDate)
        assertEquals(1, app.permissionRequester.requests)
    }

    @Test
    fun `remind once needs a date and then creates the reminder`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))
        vm.loaded()
        vm.onNextModeChange(NextReminderMode.ONCE)
        vm.onSave()
        assertEquals(setOf(EntryError.INVALID_ONE_TIME_REMINDER), vm.uiState.first { it.errors.isNotEmpty() }.errors)
        assertEquals(0, app.count("entries"))

        vm.onOnceDateChange(d("19-02-2027"))
        vm.onOnceTimeChange(LocalTime.of(10, 0))
        vm.onSave()
        vm.uiState.first { it.saved }

        val reminder = app.reminders.getPendingManualForTask(filter.id).single()
        assertEquals(d("19-02-2027"), reminder.dueDate)
        assertEquals(LocalTime.of(10, 0), reminder.dueTime)
        assertEquals("Cambio de filtro", reminder.title)
    }

    @Test
    fun `pending manual reminders of the task are ticked by default`() = runTest {
        val first = app.newManualReminder(shower, "Revisar presión", d("10-11-2026"), task = filter)
        val second = app.newManualReminder(shower, "Comprar repuesto", d("25-11-2026"), task = filter)
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))

        val pending = vm.uiState.first { it.pendingManual.size == 2 }.pendingManual
        assertEquals(listOf(first.id, second.id), pending.map { it.reminder.id })
        assertTrue(pending.all { it.checked })

        vm.onPendingReminderCheckedChange(second.id, false)
        vm.uiState.first { state -> state.pendingManual.any { !it.checked } }
        vm.onSave()
        vm.uiState.first { it.saved }

        assertEquals(ReminderState.DONE, app.reminders.get(first.id)?.state)
        assertEquals(ReminderState.PENDING, app.reminders.get(second.id)?.state)
    }

    @Test
    fun `reminders created after the form opened are not offered`() = runTest {
        val vm = viewModel(handleFor(EntryFormDestination(itemId = shower.id, taskId = filter.id)))
        vm.loaded()
        app.newManualReminder(shower, "Creado después", d("25-11-2026"), task = filter)

        vm.onDescriptionChange("algo")
        assertTrue(vm.uiState.first { it.fields?.description == "algo" }.pendingManual.isEmpty())
    }
}
