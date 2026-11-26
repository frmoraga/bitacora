package cl.francisco.bitacora.feature.items

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.usecase.ItemDraft
import cl.francisco.bitacora.domain.usecase.ItemError
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveItemResult
import cl.francisco.bitacora.navigation.ItemFormDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

/** The meter of an item (RF-01): none, km, hours or a unit the user writes. */
enum class MeterChoice { NONE, KM, HOURS, OTHER }

/** What the user typed; saved in SavedStateHandle. */
@Serializable
data class ItemFormFields(
    val name: String = "",
    val categoryId: Long? = null,
    val emoji: String = "",
    val notes: String = "",
    val meter: MeterChoice = MeterChoice.NONE,
    /** The unit typed for [MeterChoice.OTHER]. */
    val meterOther: String = "",
) {
    /** What is saved as `meter_unit`: null without a meter. */
    val meterUnit: String?
        get() = when (meter) {
            MeterChoice.NONE -> null
            MeterChoice.KM -> Item.METER_KM
            MeterChoice.HOURS -> Item.METER_HOURS
            MeterChoice.OTHER -> meterOther
        }

    companion object {
        fun meterOf(unit: String?): Pair<MeterChoice, String> = when (unit) {
            null -> MeterChoice.NONE to ""
            Item.METER_KM -> MeterChoice.KM to ""
            Item.METER_HOURS -> MeterChoice.HOURS to ""
            else -> MeterChoice.OTHER to unit
        }
    }
}

data class ItemFormUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val fields: ItemFormFields = ItemFormFields(),
    val categories: List<Category> = emptyList(),
    val errors: Set<ItemError> = emptySet(),
    /** The item has readings: its meter can no longer change (RF-01). */
    val meterLocked: Boolean = false,
    val saving: Boolean = false,
    val hasChanges: Boolean = false,
    /** Set once saved: the screen closes (and opens the new item). */
    val saved: SaveItemResult.Saved? = null,
) {
    val selectedCategory: Category? get() = categories.firstOrNull { it.id == fields.categoryId }
}

@HiltViewModel
class ItemFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    categories: CategoryRepository,
    private val items: ItemRepository,
    readings: MeterReadingRepository,
    private val saveItem: SaveItem,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<ItemFormDestination>()
    private val fieldsDraft = SavedDraft(savedStateHandle, KEY_FIELDS, ItemFormFields.serializer())
    private val initialDraft = SavedDraft(savedStateHandle, KEY_INITIAL, ItemFormFields.serializer())

    private val fields = MutableStateFlow(fieldsDraft.get())
    private val status = MutableStateFlow(Status())

    private data class Status(
        val errors: Set<ItemError> = emptySet(),
        val saving: Boolean = false,
        val saved: SaveItemResult.Saved? = null,
    )

    private val meterLocked: Flow<Boolean> =
        route.itemId?.let { id -> readings.observeByItem(id).map { it.isNotEmpty() } } ?: flowOf(false)

    val uiState: StateFlow<ItemFormUiState> = combine(categories.observeAll(), fields, status, meterLocked) { all, current, st, locked ->
        ItemFormUiState(
            loading = current == null,
            isNew = route.itemId == null,
            fields = current ?: ItemFormFields(),
            categories = all,
            errors = st.errors,
            meterLocked = locked,
            saving = st.saving,
            hasChanges = current != null && current != initialDraft.get(),
            saved = st.saved,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ItemFormUiState(isNew = route.itemId == null))

    init {
        // After process death the draft is already in SavedStateHandle: never reload over it.
        if (fields.value == null) viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val itemId = route.itemId
        val loaded = if (itemId == null) {
            ItemFormFields(categoryId = route.categoryId)
        } else {
            val item = items.get(itemId) ?: return
            val (meter, other) = ItemFormFields.meterOf(item.meterUnit)
            ItemFormFields(
                name = item.name,
                categoryId = item.categoryId,
                emoji = item.emoji.orEmpty(),
                notes = item.notes.orEmpty(),
                meter = meter,
                meterOther = other,
            )
        }
        initialDraft.set(loaded)
        setFields(loaded)
    }

    fun onNameChange(value: String) {
        val limited = if (value.codePointCount(0, value.length) > Item.NAME_MAX_LENGTH) {
            value.substring(0, value.offsetByCodePoints(0, Item.NAME_MAX_LENGTH))
        } else {
            value
        }
        edit(ItemError.NAME_REQUIRED, ItemError.NAME_TOO_LONG) { it.copy(name = limited) }
    }

    fun onCategoryChange(categoryId: Long) = edit(ItemError.CATEGORY_REQUIRED) { it.copy(categoryId = categoryId) }

    fun onEmojiChange(value: String) = edit(ItemError.EMOJI_TOO_LONG) { it.copy(emoji = value) }

    fun onNotesChange(value: String) = edit { it.copy(notes = value) }

    /** Turning the meter on starts with km, the usual one. */
    fun onHasMeterChange(enabled: Boolean) =
        editMeter { it.copy(meter = if (enabled) MeterChoice.KM else MeterChoice.NONE) }

    fun onMeterChoiceChange(choice: MeterChoice) = editMeter { it.copy(meter = choice) }

    fun onMeterOtherChange(value: String) {
        val limited = if (value.codePointCount(0, value.length) > Item.METER_UNIT_MAX_LENGTH) {
            value.substring(0, value.offsetByCodePoints(0, Item.METER_UNIT_MAX_LENGTH))
        } else {
            value
        }
        editMeter { it.copy(meterOther = limited) }
    }

    private fun editMeter(transform: (ItemFormFields) -> ItemFormFields) {
        if (uiState.value.meterLocked) return
        edit(*METER_ERRORS, transform = transform)
    }

    fun onSave() {
        val current = fields.value ?: return
        if (status.value.saving) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = saveItem(
                ItemDraft(
                    itemId = route.itemId,
                    categoryId = current.categoryId,
                    name = current.name,
                    emoji = current.emoji,
                    notes = current.notes,
                    meterUnit = current.meterUnit,
                ),
            )
            when (result) {
                is SaveItemResult.Saved -> {
                    initialDraft.set(current)
                    status.update { it.copy(saving = false, saved = result) }
                }
                is SaveItemResult.Invalid -> status.update { it.copy(saving = false, errors = result.errors) }
            }
        }
    }

    private fun edit(vararg clears: ItemError, transform: (ItemFormFields) -> ItemFormFields) {
        val current = fields.value ?: return
        setFields(transform(current))
        if (clears.isNotEmpty()) status.update { it.copy(errors = it.errors - clears.toSet()) }
    }

    private fun setFields(value: ItemFormFields) {
        fieldsDraft.set(value)
        fields.value = value
    }

    private companion object {
        const val KEY_FIELDS = "itemFormFields"
        const val KEY_INITIAL = "itemFormInitial"
        val METER_ERRORS = arrayOf(
            ItemError.METER_UNIT_REQUIRED,
            ItemError.METER_UNIT_TOO_LONG,
            ItemError.METER_UNIT_LOCKED,
            ItemError.METER_IN_USE,
        )
    }
}
