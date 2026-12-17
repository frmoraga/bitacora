package cl.francisco.bitacora.feature.tasks

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.NoticePreview
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.TaskError
import cl.francisco.bitacora.navigation.TaskFormDestination
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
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
class TaskFormViewModelTest {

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

    private fun viewModel(taskId: Long? = null) = TaskFormViewModel(
        SavedStateHandle(route = TaskFormDestination(itemId = dentist.id, taskId = taskId)),
        app.items,
        app.tasks,
        app.entries,
        app.settings,
        app.saveTask,
        app.deleteTask,
        app.mergeTasks,
        app.permissionRequester,
        app.time,
    )

    @Test
    fun `the notice preview follows the fields from the last entry`() = runTest {
        val cleaning = app.newTask(dentist, "Limpieza", Recurrence(TimeInterval(3, IntervalUnit.MONTHS)))
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = cleaning.id, date = d("10-09-2026")))
        val vm = viewModel(cleaning.id)

        val first = vm.uiState.first { it.preview != null }.preview as NoticePreview.Scheduled
        assertEquals(d("10-12-2026"), first.due)
        assertFalse(first.fromToday)
        assertEquals(7, first.overdueRepeatDays)

        vm.onIntervalValueChange("8")
        assertEquals(d("10-05-2027"), (vm.uiState.first { it.fields.intervalValue == "8" }.preview as NoticePreview.Scheduled).due)
        vm.onIntervalValueChange("")
        assertNull(vm.uiState.first { it.fields.intervalValue.isEmpty() }.preview)
        vm.onIntervalValueChange("8")

        vm.onRepeatOverdueChange(false)
        val quiet = vm.uiState.first { !it.fields.repeatOverdue }.preview as NoticePreview.Scheduled
        assertEquals(0, quiet.overdueRepeatDays)
        vm.onSave()
        vm.uiState.first { it.done }
        val saved = requireNotNull(app.tasks.get(cleaning.id))
        assertFalse(saved.repeatOverdue)
        assertEquals(Recurrence(TimeInterval(8, IntervalUnit.MONTHS)), saved.recurrence)
    }

    @Test
    fun `a new task previews from today and follows the Settings repetition`() = runTest {
        app.settings.update { it.copy(overdueRepeatDays = 0) }
        val vm = viewModel()
        assertNull(vm.uiState.first { !it.loading }.preview)
        vm.onByTimeChange(true)
        vm.onIntervalValueChange("6")
        val state = vm.uiState.first { it.preview != null }
        val preview = state.preview as NoticePreview.Scheduled
        assertTrue(preview.fromToday)
        assertEquals(d("19-05-2027"), preview.due)
        assertEquals(0, state.settingsOverdueRepeatDays)

        vm.onRemindersEnabledChange(false)
        assertEquals(NoticePreview.RemindersOff, vm.uiState.first { !it.fields.remindersEnabled }.preview)
    }

    @Test
    fun `creates a task that does not repeat and rejects duplicates`() = runTest {
        app.newTask(dentist, "Control")
        val vm = viewModel()
        vm.uiState.first { !it.loading }

        vm.onNameChange("CONTROL")
        vm.onSave()
        assertEquals(setOf(TaskError.DUPLICATE_NAME), vm.uiState.first { it.errors.isNotEmpty() }.errors)

        vm.onNameChange("Limpieza")
        vm.onSave()
        vm.uiState.first { it.done }
        val created = requireNotNull(app.tasks.findByName(dentist.id, "limpieza"))
        assertTrue(!created.repeats)
    }

    @Test
    fun `renaming keeps the repetition the task already had`() = runTest {
        val sixMonths = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))
        val control = app.newTask(dentist, "Control", sixMonths, advanceDays = 14)
        val vm = viewModel(control.id)
        assertEquals("Control", vm.uiState.first { !it.loading }.fields.name)

        vm.onNameChange("Control semestral")
        vm.onSave()
        vm.uiState.first { it.done }

        val renamed = requireNotNull(app.tasks.get(control.id))
        assertEquals("Control semestral", renamed.name)
        assertEquals(sixMonths, renamed.recurrence)
        assertEquals(14, renamed.advanceDays)
    }

    @Test
    fun `a new task starts without repetition and with the default advance notice`() = runTest {
        app.settings.update { it.copy(defaultAdvanceDays = 14) }
        val fields = viewModel().uiState.first { !it.loading }.fields
        assertTrue(!fields.repeats)
        assertEquals(14, fields.advanceDays)
        assertTrue(fields.remindersEnabled)
    }

    @Test
    fun `saves the repetition, advance notice and switch`() = runTest {
        val vm = viewModel()
        vm.uiState.first { !it.loading }
        vm.onNameChange("Control")
        vm.onByTimeChange(true)
        vm.onIntervalValueChange("6")
        vm.onIntervalUnitChange(IntervalUnit.MONTHS)
        vm.onAdvanceDaysChange(30)
        vm.onSave()
        vm.uiState.first { it.done }

        val control = requireNotNull(app.tasks.findByName(dentist.id, "control"))
        assertEquals(Recurrence(TimeInterval(6, IntervalUnit.MONTHS)), control.recurrence)
        assertEquals(30, control.advanceDays)
        assertTrue(control.remindersEnabled)
        // RF-26: the first repeating task asks for the notification permission.
        assertEquals(1, app.permissionRequester.requests)
    }

    @Test
    fun `an empty interval is rejected and the meter is offered only with a meter`() = runTest {
        val vm = viewModel()
        assertNull(vm.uiState.first { !it.loading }.meterUnit)
        vm.onNameChange("Control")
        vm.onByTimeChange(true)
        vm.onSave()
        assertEquals(setOf(TaskError.INVALID_TIME_INTERVAL), vm.uiState.first { it.errors.isNotEmpty() }.errors)

        vm.onIntervalValueChange("0")
        vm.onIntervalValueChange("12")
        assertTrue(vm.uiState.first { it.fields.intervalValue == "12" }.errors.isEmpty())
    }

    @Test
    fun `editing loads the repetition`() = runTest {
        val control = app.newTask(dentist, "Control", Recurrence(TimeInterval(1, IntervalUnit.YEARS)), advanceDays = 14)
        val fields = viewModel(control.id).uiState.first { !it.loading }.fields
        assertTrue(fields.byTime)
        assertEquals("1", fields.intervalValue)
        assertEquals(IntervalUnit.YEARS, fields.intervalUnit)
        assertEquals(14, fields.advanceDays)
    }

    @Test
    fun `a task without entries is deleted after confirming`() = runTest {
        val cleaning = app.newTask(dentist, "Limpieza")
        val vm = viewModel(cleaning.id)
        vm.uiState.first { !it.loading }

        vm.onDeleteRequest()
        assertEquals(TaskDeleteDialog.ConfirmDelete, vm.uiState.first { it.deleteDialog != null }.deleteDialog)
        vm.onDeleteConfirm()

        vm.uiState.first { it.done }
        assertNull(app.tasks.get(cleaning.id))
    }

    @Test
    fun `a task with entries is merged into another one`() = runTest {
        val control = app.newTask(dentist, "Control")
        val duplicate = app.newTask(dentist, "Control dental")
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = duplicate.id, date = d("01-06-2026")))
        val vm = viewModel(duplicate.id)
        vm.uiState.first { !it.loading }

        vm.onDeleteRequest()
        val merge = vm.uiState.first { it.deleteDialog != null }.deleteDialog as TaskDeleteDialog.Merge
        assertEquals(1, merge.entryCount)
        assertEquals(listOf(control.id), merge.targets.map { it.id })
        vm.onMergeInto(control.id)

        vm.uiState.first { it.done }
        assertNull(app.tasks.get(duplicate.id))
        assertEquals(1, app.entries.countByTask(control.id))
    }

    @Test
    fun `a task with entries and nothing to merge into cannot be deleted`() = runTest {
        val only = app.newTask(dentist, "Control")
        app.saveEntry(EntryDraft(itemId = dentist.id, taskId = only.id, date = d("01-06-2026")))
        val vm = viewModel(only.id)
        vm.uiState.first { !it.loading }

        vm.onDeleteRequest()
        assertEquals(TaskDeleteDialog.CannotDelete(1), vm.uiState.first { it.deleteDialog != null }.deleteDialog)
    }
}
