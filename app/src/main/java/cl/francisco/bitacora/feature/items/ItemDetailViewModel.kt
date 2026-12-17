package cl.francisco.bitacora.feature.items

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.notifications.NotificationPermissionRequester
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.ItemDeletionSummary
import cl.francisco.bitacora.domain.model.ItemDetail
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.usecase.DeleteEntry
import cl.francisco.bitacora.domain.usecase.DeleteItem
import cl.francisco.bitacora.domain.usecase.DeleteMeterReading
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ObserveItemDetail
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveEntryResult
import cl.francisco.bitacora.domain.usecase.SetItemArchived
import cl.francisco.bitacora.navigation.ItemDetailDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class HistoryRow(val entry: Entry, val taskName: String)

/** "Lo hice hoy" was saved (RF-34): the screen offers to undo it. */
data class QuickEntry(val entryId: Long, val taskName: String)

data class ItemDetailUiState(
    val loading: Boolean = true,
    /** Null once loaded means the item no longer exists. */
    val detail: ItemDetail? = null,
    /** Task chip selected in the history; null shows every task. */
    val historyFilter: Long? = null,
    /** Tasks that have entries, for the history chips. */
    val historyTasks: List<Task> = emptyList(),
    val history: List<HistoryRow> = emptyList(),
    /** Non-null while the delete confirmation is open. */
    val deletion: ItemDeletionSummary? = null,
    /** Non-null while asking to delete this meter reading. */
    val readingToDelete: MeterReading? = null,
    /** True after the item was deleted: the screen closes. */
    val closed: Boolean = false,
    /** Non-null right after "Lo hice hoy", until its "Deshacer" message goes away. */
    val quickEntry: QuickEntry? = null,
    val today: LocalDate,
)

@HiltViewModel
class ItemDetailViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    observeItemDetail: ObserveItemDetail,
    private val setItemArchived: SetItemArchived,
    private val deleteItem: DeleteItem,
    private val deleteMeterReading: DeleteMeterReading,
    private val time: TimeProvider,
    private val saveEntry: SaveEntry,
    private val deleteEntry: DeleteEntry,
    private val permissionRequester: NotificationPermissionRequester,
) : ViewModel() {

    private val itemId = savedStateHandle.toRoute<ItemDetailDestination>().itemId
    private val historyFilter = savedStateHandle.getStateFlow<Long?>(KEY_FILTER, null)
    private val dialog = MutableStateFlow(DialogState())

    private data class DialogState(
        val deletion: ItemDeletionSummary? = null,
        val deleting: Boolean = false,
        val closed: Boolean = false,
        val readingToDelete: MeterReading? = null,
        val quickEntry: QuickEntry? = null,
    )

    /** Tasks whose "Lo hice hoy" is being saved: a second tap does nothing. */
    private val quickSaving = mutableSetOf<Long>()

    val uiState: StateFlow<ItemDetailUiState> = combine(
        observeItemDetail(itemId),
        historyFilter,
        dialog,
    ) { detail, filter, dialogState ->
        val tasksWithEntries = detail?.tasks.orEmpty().filter { it.entryCount > 0 }.map { it.task }
        // A filter on a task that no longer has entries falls back to "all".
        val activeFilter = filter?.takeIf { id -> tasksWithEntries.any { it.id == id } }
        ItemDetailUiState(
            loading = dialogState.deleting,
            detail = detail,
            historyFilter = activeFilter,
            historyTasks = tasksWithEntries,
            history = detail?.entries.orEmpty()
                .filter { activeFilter == null || it.taskId == activeFilter }
                .map { HistoryRow(it, detail?.taskName(it.taskId).orEmpty()) },
            deletion = dialogState.deletion,
            readingToDelete = dialogState.readingToDelete,
            closed = dialogState.closed,
            quickEntry = dialogState.quickEntry,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ItemDetailUiState(today = time.today()))

    fun onHistoryFilterChange(taskId: Long?) {
        savedStateHandle[KEY_FILTER] = taskId
    }

    fun onArchivedChange(archived: Boolean) {
        viewModelScope.launch { setItemArchived(itemId, archived) }
    }

    fun onDeleteRequest() {
        viewModelScope.launch {
            val summary = deleteItem.summary(itemId) ?: return@launch
            dialog.update { it.copy(deletion = summary) }
        }
    }

    fun onDeleteDismiss() {
        dialog.update { it.copy(deletion = null) }
    }

    fun onDeleteConfirm() {
        dialog.update { it.copy(deletion = null, deleting = true) }
        viewModelScope.launch {
            deleteItem(itemId)
            dialog.update { it.copy(closed = true) }
        }
    }

    /** Only readings taken with "Actualizar km": the others belong to an entry. */
    fun onDeleteReadingRequest(reading: MeterReading) {
        if (reading.entryId == null) dialog.update { it.copy(readingToDelete = reading) }
    }

    fun onDeleteReadingDismiss() {
        dialog.update { it.copy(readingToDelete = null) }
    }

    fun onDeleteReadingConfirm() {
        val reading = dialog.value.readingToDelete ?: return
        dialog.update { it.copy(readingToDelete = null) }
        viewModelScope.launch { deleteMeterReading(reading.id) }
    }

    /**
     * "Lo hice hoy" (RF-34): an entry dated today with nothing else, saved like the form does, so
     * the next date is recalculated. Not offered (and ignored) once the task has an entry today.
     */
    fun onDoneToday(taskId: Long) {
        val summary = uiState.value.detail?.tasks?.firstOrNull { it.task.id == taskId } ?: return
        val today = time.today()
        if (summary.lastEntry?.date == today || !quickSaving.add(taskId)) return
        viewModelScope.launch {
            try {
                val result = saveEntry(EntryDraft(itemId = itemId, taskId = taskId, date = today))
                if (result is SaveEntryResult.Saved) {
                    if (summary.task.generatesReminder) permissionRequester.requestIfNeeded()
                    dialog.update { it.copy(quickEntry = QuickEntry(result.entryId, summary.task.name)) }
                }
            } finally {
                quickSaving.remove(taskId)
            }
        }
    }

    /** "Deshacer": deletes the quick entry, which brings back the previous next date. */
    fun onUndoQuickEntry(entryId: Long) {
        dialog.update { it.copy(quickEntry = null) }
        viewModelScope.launch { deleteEntry(entryId) }
    }

    fun onQuickEntryShown() {
        dialog.update { it.copy(quickEntry = null) }
    }

    private companion object {
        const val KEY_FILTER = "historyFilter"
    }
}
