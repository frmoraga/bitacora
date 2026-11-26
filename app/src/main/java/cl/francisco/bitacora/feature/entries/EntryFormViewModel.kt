package cl.francisco.bitacora.feature.entries

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.files.AttachmentImporter
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.files.ImportResult
import cl.francisco.bitacora.core.notifications.ApplicationScope
import cl.francisco.bitacora.core.notifications.NotificationPermissionRequester
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.core.ui.components.AttachmentTile
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.PendingAttachment
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.EntryError
import cl.francisco.bitacora.domain.usecase.OneTimeReminderDraft
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveEntryResult
import cl.francisco.bitacora.domain.usecase.SaveMeterReading
import cl.francisco.bitacora.navigation.EntryFormDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** "Próximo recordatorio" for a task that does not repeat (RF-09). */
enum class NextReminderMode {
    /** "Sin recordatorio", the default. */
    NONE,

    /** "Repetir cada…": sets the task's repetition. */
    REPEAT,

    /** "Recordar una vez el…": a manual reminder. */
    ONCE,
}

/** What the user typed, kept in SavedStateHandle. Cost and meter hold digits only. */
@Serializable
data class EntryFormFields(
    val taskName: String = "",
    val dateEpochDay: Long,
    val description: String = "",
    val outcome: String = "",
    val place: String = "",
    val cost: String = "",
    val meter: String = "",
    val nextMode: NextReminderMode = NextReminderMode.NONE,
    val repeatValue: String = "",
    val repeatUnit: IntervalUnit = IntervalUnit.MONTHS,
    /** "Repetir cada…" by meter too, for items with one. */
    val repeatMeter: String = "",
    val onceDateEpochDay: Long? = null,
    /** Minutes since midnight. */
    val onceTimeMinutes: Int? = null,
    /** Pending manual reminders the user unticked; the rest are completed on save (SPEC §5.6). */
    val uncheckedReminderIds: Set<Long> = emptySet(),
    /** Photos and PDFs picked here, already processed into the pending folder (SPEC §10). */
    val pendingAttachments: List<PendingAttachmentFields> = emptyList(),
    /** Saved attachments the user removed; they go when the entry is saved (RF-20). */
    val removedAttachmentIds: Set<Long> = emptySet(),
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay)

    val onceDate: LocalDate? get() = onceDateEpochDay?.let(LocalDate::ofEpochDay)

    val onceTime: LocalTime? get() = onceTimeMinutes?.let { LocalTime.of(it / 60, it % 60) }
}

/** [PendingAttachment] as it is kept in the draft. */
@Serializable
data class PendingAttachmentFields(
    val fileName: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
) {
    fun toDomain() = PendingAttachment(fileName, displayName, mimeType, sizeBytes)

    companion object {
        fun of(attachment: PendingAttachment) =
            PendingAttachmentFields(attachment.fileName, attachment.displayName, attachment.mimeType, attachment.sizeBytes)
    }
}

/** Why an attachment was not added, shown under the attachments until the next action. */
sealed interface AttachmentNotice {
    data class TooLarge(val displayName: String) : AttachmentNotice

    data class Unreadable(val displayName: String) : AttachmentNotice

    /** More were picked than fit in 10: only [added] went in. */
    data class LimitReached(val added: Int) : AttachmentNotice

    data object NoCamera : AttachmentNotice
}

/** The task repeats: when its automatic reminder will be after saving (RF-09). */
data class RepeatingPreview(
    val taskId: Long,
    val recurrence: Recurrence,
    val remindersEnabled: Boolean,
    val dueDate: LocalDate?,
    val dueMeter: Long?,
)

/** A pending manual reminder of the task, ticked to be marked as done with this entry. */
data class PendingManualReminder(val reminder: Reminder, val checked: Boolean)

data class EntryFormUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val itemName: String = "",
    val itemEmoji: String = "",
    val meterUnit: String? = null,
    val fields: EntryFormFields? = null,
    val taskSuggestions: List<String> = emptyList(),
    /** The typed task does not exist yet: saving creates it. */
    val createsTask: Boolean = false,
    val placeSuggestions: List<String> = emptyList(),
    /** The typed meter is lower than this earlier reading: probably a typo (RF-16). */
    val meterWarning: MeterReading? = null,
    /** Non-null shows the "Igual que la última vez" chip (RF-08). */
    val sameAsLast: EntrySuggestions.LastValues? = null,
    /** Non-null when the chosen task repeats; otherwise the user picks a [NextReminderMode]. */
    val repeating: RepeatingPreview? = null,
    val pendingManual: List<PendingManualReminder> = emptyList(),
    /** Saved ones not removed, then the pending ones, in the order they were added. */
    val attachments: List<AttachmentTile> = emptyList(),
    /** Files still being processed; saving waits for them. */
    val importing: Int = 0,
    val attachmentNotice: AttachmentNotice? = null,
    val errors: Set<EntryError> = emptySet(),
    val saving: Boolean = false,
    val hasChanges: Boolean = false,
    /** Set once saved: the screen closes. */
    val saved: Boolean = false,
    val today: LocalDate,
) {
    val canAddAttachments: Boolean get() = attachments.size + importing < Attachment.MAX_PER_ENTRY
}

/** Entry form (RF-07 to RF-10), with its attachments (RF-19, RF-20). */
@HiltViewModel
class EntryFormViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    items: ItemRepository,
    categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    reminders: ReminderRepository,
    private val readings: MeterReadingRepository,
    attachments: AttachmentRepository,
    private val storage: AttachmentStorage,
    private val importer: AttachmentImporter,
    private val saveEntry: SaveEntry,
    private val permissionRequester: NotificationPermissionRequester,
    @param:ApplicationScope private val appScope: CoroutineScope,
    private val time: TimeProvider,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<EntryFormDestination>()
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, EntryFormFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, EntryFormFields.serializer())

    private val fields = MutableStateFlow(fieldsDraft.get())
    private val status = MutableStateFlow(Status())

    private data class Status(
        val errors: Set<EntryError> = emptySet(),
        val saving: Boolean = false,
        val saved: Boolean = false,
        val importing: Int = 0,
        val notice: AttachmentNotice? = null,
    )

    /** One file at a time: a full-size photo already takes tens of megabytes to decode. */
    private val importQueue = Mutex()

    private val savedAttachments: Flow<List<AttachmentTile>> =
        (route.entryId?.let { attachments.observeByEntry(it) } ?: flowOf(emptyList()))
            .map { list -> list.map { AttachmentTile.saved(it, storage) } }
            .flowOn(Dispatchers.IO)

    private data class Context(
        val item: Item?,
        val itemEmoji: String,
        val tasks: List<Task>,
        val entries: List<Entry>,
        val places: List<String>,
        val pending: List<Reminder> = emptyList(),
        val readings: List<MeterReading> = emptyList(),
    )

    private val context = combine(
        combine(
            items.observe(route.itemId),
            categories.observeAll(),
            tasks.observeByItem(route.itemId),
            entries.observeByItem(route.itemId),
            entries.observePlaces(),
        ) { item, allCategories, itemTasks, itemEntries, places ->
            val emoji = item?.emoji ?: allCategories.firstOrNull { it.id == item?.categoryId }?.emoji.orEmpty()
            Context(item, emoji, itemTasks, itemEntries, places)
        },
        reminders.observePendingByItem(route.itemId),
        readings.observeByItem(route.itemId),
    ) { base, pending, itemReadings -> base.copy(pending = pending, readings = itemReadings) }

    val uiState: StateFlow<EntryFormUiState> = combine(context, savedAttachments, fields, status) { ctx, saved, current, st ->
        val matching = current?.let { EntrySuggestions.matchingTask(it.taskName, ctx.tasks) }
        val lastValues = EntrySuggestions.lastValues(matching, ctx.entries, route.entryId)
        EntryFormUiState(
            loading = current == null,
            isNew = route.entryId == null,
            itemName = ctx.item?.name.orEmpty(),
            itemEmoji = ctx.itemEmoji,
            meterUnit = ctx.item?.meterUnit,
            fields = current,
            taskSuggestions = current?.let { EntrySuggestions.tasks(it.taskName, ctx.tasks, ctx.entries) }.orEmpty(),
            createsTask = current != null && current.taskName.isNotBlank() && matching == null,
            placeSuggestions = current?.let { EntrySuggestions.places(it.place, ctx.places) }.orEmpty(),
            meterWarning = current?.meter?.toLongOrNull()?.let { value ->
                // The reading of the entry being edited is the one this value replaces.
                val others = ctx.readings.filter { route.entryId == null || it.entryId != route.entryId }
                SaveMeterReading.higherEarlierReading(others, current.date, value)
            },
            // Hidden once the fields already hold those values.
            sameAsLast = lastValues?.takeUnless { current != null && it.place.orEmpty() == current.place && costOf(it) == current.cost },
            repeating = if (current != null && matching != null && matching.repeats) {
                EntrySuggestions.repeatingPreview(
                    task = matching,
                    formDate = current.date,
                    formMeter = current.meter.toLongOrNull()?.takeIf { ctx.item?.hasMeter == true },
                    itemEntries = ctx.entries,
                    editingEntryId = route.entryId,
                    itemReadings = ctx.readings,
                )
            } else {
                null
            },
            pendingManual = if (current != null && matching != null) pendingFor(matching, ctx.pending, current) else emptyList(),
            attachments = current?.let { tilesOf(saved, it) }.orEmpty(),
            importing = st.importing,
            attachmentNotice = st.notice,
            errors = st.errors,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            saved = st.saved,
            today = time.today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EntryFormUiState(isNew = route.entryId == null, today = time.today()))

    init {
        // After process death the draft is already in SavedStateHandle: never reload over it.
        if (fields.value == null) viewModelScope.launch { load(reminders) } else viewModelScope.launch { dropMissingPending() }
    }

    /** Pending files older than a day are cleaned up at start: a draft that old loses them. */
    private suspend fun dropMissingPending() {
        val current = fields.value ?: return
        val present = withContext(Dispatchers.IO) {
            current.pendingAttachments.filter { storage.pendingFile(it.fileName).exists() }
        }
        if (present.size != current.pendingAttachments.size) edit { it.copy(pendingAttachments = present) }
    }

    private fun tilesOf(saved: List<AttachmentTile>, current: EntryFormFields): List<AttachmentTile> =
        saved.filter { it.attachmentId !in current.removedAttachmentIds } +
            current.pendingAttachments.map { AttachmentTile.pending(it.toDomain(), storage) }

    private suspend fun load(reminders: ReminderRepository) {
        val entryId = route.entryId
        val loaded = if (entryId == null) {
            // Only reminders that exist when the form opens are offered for completion (SPEC §5.6).
            savedStateHandle[KEY_PENDING_AT_OPEN] = reminders.getPending()
                .filter { it.itemId == route.itemId && it.source == ReminderSource.MANUAL }
                .map { it.id }
                .toLongArray()
            EntryFormFields(
                taskName = route.taskId?.let { tasks.get(it)?.name }.orEmpty(),
                dateEpochDay = time.today().toEpochDay(),
            )
        } else {
            val entry = entries.get(entryId) ?: return
            EntryFormFields(
                taskName = tasks.get(entry.taskId)?.name.orEmpty(),
                dateEpochDay = entry.date.toEpochDay(),
                description = entry.description.orEmpty(),
                outcome = entry.outcome.orEmpty(),
                place = entry.place.orEmpty(),
                cost = entry.costClp?.toString().orEmpty(),
                meter = readings.getByEntry(entry.id)?.value?.toString().orEmpty(),
            )
        }
        initialDraft.set(loaded)
        setFields(loaded)
    }

    /** Pending manual reminders of [task] that existed when a new entry's form opened. */
    private fun pendingFor(task: Task, pending: List<Reminder>, current: EntryFormFields): List<PendingManualReminder> {
        val atOpen = savedStateHandle.get<LongArray>(KEY_PENDING_AT_OPEN)?.toSet() ?: return emptyList()
        return pending
            .filter { it.id in atOpen && it.taskId == task.id && it.source == ReminderSource.MANUAL }
            .sortedWith(compareBy(nullsLast()) { it.dueDate })
            .map { PendingManualReminder(it, checked = it.id !in current.uncheckedReminderIds) }
    }

    fun onTaskNameChange(value: String) = edit(EntryError.TASK_REQUIRED, EntryError.TASK_NOT_FOUND) { it.copy(taskName = value) }

    fun onDateChange(date: LocalDate) = edit(EntryError.FUTURE_DATE) { it.copy(dateEpochDay = date.toEpochDay()) }

    fun onDescriptionChange(value: String) = edit { it.copy(description = value) }

    fun onOutcomeChange(value: String) = edit { it.copy(outcome = value) }

    fun onPlaceChange(value: String) = edit { it.copy(place = value) }

    /** Keeps digits only, at most 9 (999.999.999 is the maximum, SPEC §5.9). */
    fun onCostChange(value: String) =
        edit(EntryError.COST_OUT_OF_RANGE) { it.copy(cost = value.filter(Char::isDigit).take(MAX_COST_DIGITS)) }

    fun onMeterChange(value: String) =
        edit(EntryError.NEGATIVE_METER) { it.copy(meter = value.filter(Char::isDigit).take(MAX_METER_DIGITS)) }

    fun onSameAsLast() {
        val last = uiState.value.sameAsLast ?: return
        edit(EntryError.COST_OUT_OF_RANGE) { it.copy(place = last.place.orEmpty(), cost = costOf(last)) }
    }

    fun onNextModeChange(mode: NextReminderMode) =
        edit(EntryError.INVALID_RECURRENCE, EntryError.INVALID_ONE_TIME_REMINDER) { it.copy(nextMode = mode) }

    fun onRepeatValueChange(value: String) =
        edit(EntryError.INVALID_RECURRENCE) { it.copy(repeatValue = value.filter(Char::isDigit).take(3)) }

    fun onRepeatUnitChange(unit: IntervalUnit) = edit { it.copy(repeatUnit = unit) }

    fun onRepeatMeterChange(value: String) =
        edit(EntryError.INVALID_RECURRENCE) { it.copy(repeatMeter = value.filter(Char::isDigit).take(MAX_INTERVAL_DIGITS)) }

    fun onOnceDateChange(date: LocalDate) =
        edit(EntryError.INVALID_ONE_TIME_REMINDER) { it.copy(onceDateEpochDay = date.toEpochDay()) }

    fun onOnceTimeChange(time: LocalTime?) = edit { it.copy(onceTimeMinutes = time?.let { t -> t.hour * 60 + t.minute }) }

    /** A new file for the camera app to write; kept in SavedStateHandle in case the process dies meanwhile. */
    fun newCameraTarget(): Uri {
        val file = storage.newCameraFile()
        savedStateHandle[KEY_CAMERA_FILE] = file.name
        return storage.uriFor(file)
    }

    fun onPhotoTaken(taken: Boolean) {
        val name = savedStateHandle.remove<String>(KEY_CAMERA_FILE) ?: return
        val file = File(storage.cameraDirectory, name)
        if (taken) {
            import { importer.importCameraPhoto(file) }
        } else {
            viewModelScope.launch(Dispatchers.IO) { file.delete() }
        }
    }

    fun onCameraUnavailable() {
        savedStateHandle.remove<String>(KEY_CAMERA_FILE)
        status.update { it.copy(notice = AttachmentNotice.NoCamera) }
    }

    /** Photos from the gallery; those beyond 10 attachments are left out with a notice (RF-19). */
    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val accepted = uris.take(room())
        status.update { it.copy(notice = if (accepted.size < uris.size) AttachmentNotice.LimitReached(accepted.size) else null) }
        accepted.forEach { uri -> import { importer.importImage(uri) } }
    }

    fun onPdfPicked(uri: Uri?) {
        if (uri == null) return
        if (room() == 0) {
            status.update { it.copy(notice = AttachmentNotice.LimitReached(0)) }
            return
        }
        status.update { it.copy(notice = null) }
        import { importer.importPdf(uri) }
    }

    /** Pending files go right away; saved ones when the entry is saved (RF-20). */
    fun onRemoveAttachment(key: String) {
        val tile = uiState.value.attachments.firstOrNull { it.key == key } ?: return
        status.update { it.copy(notice = null, errors = it.errors - EntryError.TOO_MANY_ATTACHMENTS) }
        val savedId = tile.attachmentId
        if (savedId != null) {
            edit { it.copy(removedAttachmentIds = it.removedAttachmentIds + savedId) }
        } else {
            val fileName = tile.file.name
            edit { current -> current.copy(pendingAttachments = current.pendingAttachments.filterNot { it.fileName == fileName }) }
            appScope.launch { storage.discardPending(listOf(fileName)) }
        }
    }

    private fun room(): Int {
        val state = uiState.value
        return (Attachment.MAX_PER_ENTRY - state.attachments.size - status.value.importing).coerceAtLeast(0)
    }

    private fun import(block: suspend () -> ImportResult) {
        status.update { it.copy(importing = it.importing + 1) }
        viewModelScope.launch {
            val result = try {
                importQueue.withLock { block() }
            } finally {
                status.update { it.copy(importing = it.importing - 1) }
            }
            when (result) {
                is ImportResult.Imported -> edit(EntryError.TOO_MANY_ATTACHMENTS) {
                    it.copy(pendingAttachments = it.pendingAttachments + PendingAttachmentFields.of(result.attachment))
                }
                is ImportResult.TooLarge -> status.update { it.copy(notice = AttachmentNotice.TooLarge(result.displayName)) }
                is ImportResult.Unreadable -> status.update { it.copy(notice = AttachmentNotice.Unreadable(result.displayName)) }
            }
        }
    }

    /** Leaving without saving: the processed files will not be needed. */
    override fun onCleared() {
        if (status.value.saved) return
        val pending = fields.value?.pendingAttachments.orEmpty().map { it.fileName }
        if (pending.isNotEmpty()) appScope.launch { storage.discardPending(pending) }
    }

    fun onPendingReminderCheckedChange(reminderId: Long, checked: Boolean) = edit {
        it.copy(uncheckedReminderIds = if (checked) it.uncheckedReminderIds - reminderId else it.uncheckedReminderIds + reminderId)
    }

    fun onSave() {
        val current = fields.value ?: return
        if (status.value.saving || status.value.importing > 0) return
        val state = uiState.value
        val chooses = state.repeating == null
        val hasMeter = state.meterUnit != null
        val newRecurrence = if (chooses && current.nextMode == NextReminderMode.REPEAT) {
            repetitionOf(current, hasMeter)
        } else {
            null
        }
        val once = if (chooses && current.nextMode == NextReminderMode.ONCE) {
            val date = current.onceDate ?: run {
                status.update { it.copy(errors = it.errors + EntryError.INVALID_ONE_TIME_REMINDER) }
                return
            }
            OneTimeReminderDraft(date = date, time = current.onceTime)
        } else {
            null
        }
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = saveEntry(
                EntryDraft(
                    entryId = route.entryId,
                    itemId = route.itemId,
                    taskName = current.taskName,
                    date = current.date,
                    description = current.description,
                    outcome = current.outcome,
                    place = current.place,
                    costClp = current.cost.toLongOrNull(),
                    meterValue = current.meter.toLongOrNull()?.takeIf { hasMeter },
                    completeReminderIds = state.pendingManual.filter { it.checked }.map { it.reminder.id }.toSet(),
                    newRecurrence = newRecurrence,
                    oneTimeReminder = once,
                    newAttachments = current.pendingAttachments.map { it.toDomain() },
                    removeAttachmentIds = current.removedAttachmentIds,
                ),
            )
            when (result) {
                is SaveEntryResult.Saved -> {
                    val remindsAgain = state.repeating?.remindersEnabled == true || newRecurrence != null || once != null
                    if (remindsAgain) permissionRequester.requestIfNeeded()
                    initialDraft.set(current)
                    status.update { it.copy(saving = false, saved = true) }
                }
                is SaveEntryResult.Invalid -> status.update { it.copy(saving = false, errors = result.errors) }
            }
        }
    }

    private fun edit(vararg clears: EntryError, transform: (EntryFormFields) -> EntryFormFields) {
        val current = fields.value ?: return
        setFields(transform(current))
        if (clears.isNotEmpty()) status.update { it.copy(errors = it.errors - clears.toSet()) }
    }

    private fun setFields(value: EntryFormFields) {
        fieldsDraft.set(value)
        fields.value = value
    }

    private fun costOf(values: EntrySuggestions.LastValues): String = values.costClp?.toString().orEmpty()

    /**
     * "Repetir cada…": by time, by meter or both. A blank time is left out only when a meter
     * interval was typed; otherwise it goes as invalid so the field shows the error.
     */
    private fun repetitionOf(fields: EntryFormFields, hasMeter: Boolean): Recurrence {
        val meter = fields.repeatMeter.takeIf { hasMeter && it.isNotBlank() }?.let { it.toLongOrNull() ?: 0 }
        val time = if (fields.repeatValue.isBlank() && meter != null) {
            null
        } else {
            TimeInterval(fields.repeatValue.toIntOrNull() ?: 0, fields.repeatUnit)
        }
        return Recurrence(time = time, meter = meter)
    }

    private companion object {
        const val KEY_FIELDS = "entryFormFields"
        const val KEY_INITIAL = "entryFormInitial"
        const val KEY_PENDING_AT_OPEN = "entryFormPendingAtOpen"
        const val KEY_CAMERA_FILE = "entryFormCameraFile"
        const val MAX_COST_DIGITS = 9
        const val MAX_METER_DIGITS = 9
        const val MAX_INTERVAL_DIGITS = 7
    }
}
