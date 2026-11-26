package cl.francisco.bitacora.feature.reminders

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.usecase.ReminderError
import cl.francisco.bitacora.navigation.ReminderFormDestination
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import cl.francisco.bitacora.testutil.afterProcessDeath
import cl.francisco.bitacora.testutil.d
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class ReminderFormViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var app: TestApp
    private lateinit var dentist: Item

    @Before
    fun setUp() = runTest {
        app = TestApp()
        dentist = app.newItem("Dentista", "Salud")
    }

    @After
    fun tearDown() = app.close()

    private fun viewModel(handle: SavedStateHandle) = ReminderFormViewModel(
        savedStateHandle = handle,
        items = app.items,
        categories = app.categories,
        tasks = app.tasks,
        reminders = app.reminders,
        settings = app.settings,
        saveManualReminder = app.saveManualReminder,
        deleteReminder = app.deleteReminder,
        completeReminder = app.completeReminder,
        permissionRequester = app.permissionRequester,
        time = app.time,
    )

    private fun handleFor(route: ReminderFormDestination) = SavedStateHandle(route = route)

    private suspend fun ReminderFormViewModel.loaded() = uiState.first { !it.loading && it.itemName.isNotEmpty() }

    @Test
    fun `a new reminder from a task starts with its name and the default advance notice`() = runTest {
        val control = app.newTask(dentist, "Control")
        val state = viewModel(handleFor(ReminderFormDestination(itemId = dentist.id, taskId = control.id))).loaded()
        assertTrue(state.isNew)
        assertEquals("Control", state.fields.title)
        assertEquals(control.id, state.fields.taskId)
        assertEquals(7, state.fields.advanceDays)
        assertNull(state.fields.date)
    }

    @Test
    fun `adding a time suggests notifying the day before, unless the user chose`() = runTest {
        val vm = viewModel(handleFor(ReminderFormDestination(itemId = dentist.id)))
        vm.loaded()
        vm.onTimeChange(LocalTime.of(15, 30))
        assertEquals(1, vm.uiState.first { it.fields.timeMinutes != null }.fields.advanceDays)

        val chosen = viewModel(handleFor(ReminderFormDestination(itemId = dentist.id)))
        chosen.loaded()
        chosen.onAdvanceDaysChange(3)
        chosen.onTimeChange(LocalTime.of(15, 30))
        assertEquals(3, chosen.uiState.first { it.fields.timeMinutes != null }.fields.advanceDays)
    }

    @Test
    fun `choosing a task fills an empty title`() = runTest {
        val control = app.newTask(dentist, "Control")
        val vm = viewModel(handleFor(ReminderFormDestination(itemId = dentist.id)))
        vm.uiState.first { it.tasks.isNotEmpty() && !it.loading }
        vm.onTaskChange(control.id)
        assertEquals("Control", vm.uiState.first { it.fields.taskId == control.id }.fields.title)
    }

    @Test
    fun `saves the dentist appointment of the spec example`() = runTest {
        val vm = viewModel(handleFor(ReminderFormDestination(itemId = dentist.id)))
        vm.loaded()
        vm.onSave()
        assertEquals(
            setOf(ReminderError.TITLE_REQUIRED, ReminderError.DATE_REQUIRED),
            vm.uiState.first { it.errors.isNotEmpty() }.errors,
        )

        vm.onTitleChange("Hora al dentista")
        vm.onDateChange(d("05-12-2026"))
        vm.onTimeChange(LocalTime.of(15, 30))
        vm.onAdvanceMinutesChange(120)
        vm.onSave()
        vm.uiState.first { it.done }

        val reminder = app.reminders.getPending().single()
        assertEquals("Hora al dentista", reminder.title)
        assertEquals(d("05-12-2026"), reminder.dueDate)
        assertEquals(LocalTime.of(15, 30), reminder.dueTime)
        assertEquals(1, reminder.advanceDays)
        assertEquals(120, reminder.advanceMinutes)
        assertEquals(1, app.permissionRequester.requests)
    }

    @Test
    fun `editing loads it, survives process death and can mark it done`() = runTest {
        val reminder = app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))
        val handle = handleFor(ReminderFormDestination(itemId = dentist.id, reminderId = reminder.id))
        val first = viewModel(handle)
        assertEquals("Hora al dentista", first.loaded().fields.title)
        first.onNoteChange("Llevar radiografía")

        val restored = viewModel(handle.afterProcessDeath())
        val state = restored.loaded()
        assertEquals("Llevar radiografía", state.fields.note)
        assertTrue(state.hasChanges)

        restored.onMarkDone()
        restored.uiState.first { it.done }
        assertEquals(ReminderState.DONE, app.reminders.get(reminder.id)?.state)
    }

    @Test
    fun `deleting asks first`() = runTest {
        val reminder = app.newManualReminder(dentist, "Hora al dentista", d("05-12-2026"))
        val vm = viewModel(handleFor(ReminderFormDestination(itemId = dentist.id, reminderId = reminder.id)))
        vm.loaded()
        vm.onDeleteRequest()
        assertTrue(vm.uiState.first { it.confirmDelete }.confirmDelete)
        vm.onDeleteConfirm()
        vm.uiState.first { it.done }
        assertNull(app.reminders.get(reminder.id))
    }
}
