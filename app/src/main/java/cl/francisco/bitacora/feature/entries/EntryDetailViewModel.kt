package cl.francisco.bitacora.feature.entries

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.core.ui.components.AttachmentTile
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.usecase.DeleteEntry
import cl.francisco.bitacora.navigation.EntryDetailDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** An entry with the names it is shown with and its meter reading, if any. */
data class EntryDetails(
    val entry: Entry,
    val itemName: String,
    val itemEmoji: String,
    val taskName: String,
    val meter: Long? = null,
    val meterUnit: String? = null,
    val attachments: List<AttachmentTile> = emptyList(),
)

data class EntryDetailUiState(
    val loading: Boolean = true,
    /** Null once loaded means the entry no longer exists. */
    val details: EntryDetails? = null,
    val confirmDelete: Boolean = false,
    /** True after deleting: the screen closes. */
    val closed: Boolean = false,
    val today: LocalDate,
)

/** Entry detail (RF-11) with its attachment thumbnails. */
@HiltViewModel
class EntryDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    entries: EntryRepository,
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val readings: MeterReadingRepository,
    private val attachments: AttachmentRepository,
    private val storage: AttachmentStorage,
    private val deleteEntry: DeleteEntry,
    private val time: TimeProvider,
) : ViewModel() {

    private val entryId = savedStateHandle.toRoute<EntryDetailDestination>().entryId
    private val status = MutableStateFlow(Status())

    private data class Status(val confirmDelete: Boolean = false, val deleting: Boolean = false, val closed: Boolean = false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val details: Flow<EntryDetails?> = entries.observe(entryId).flatMapLatest { entry ->
        if (entry == null) {
            flowOf(null)
        } else {
            combine(
                items.observe(entry.itemId),
                categories.observeAll(),
                tasks.observe(entry.taskId),
                readings.observeByItem(entry.itemId),
                attachments.observeByEntry(entry.id)
                    .map { list -> list.map { AttachmentTile.saved(it, storage) } }
                    .flowOn(Dispatchers.IO),
            ) { item, all, task, itemReadings, tiles ->
                EntryDetails(
                    entry = entry,
                    itemName = item?.name.orEmpty(),
                    itemEmoji = item?.emoji ?: all.firstOrNull { it.id == item?.categoryId }?.emoji.orEmpty(),
                    taskName = task?.name.orEmpty(),
                    meter = itemReadings.firstOrNull { it.entryId == entry.id }?.value,
                    meterUnit = item?.meterUnit,
                    attachments = tiles,
                )
            }
        }
    }

    val uiState: StateFlow<EntryDetailUiState> = combine(details, status) { current, st ->
        EntryDetailUiState(
            loading = st.deleting,
            details = current,
            confirmDelete = st.confirmDelete,
            closed = st.closed,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EntryDetailUiState(today = time.today()))

    fun onDeleteRequest() = status.update { it.copy(confirmDelete = true) }

    fun onDeleteDismiss() = status.update { it.copy(confirmDelete = false) }

    fun onDeleteConfirm() {
        status.update { it.copy(confirmDelete = false, deleting = true) }
        viewModelScope.launch {
            deleteEntry(entryId)
            status.update { it.copy(closed = true) }
        }
    }
}
