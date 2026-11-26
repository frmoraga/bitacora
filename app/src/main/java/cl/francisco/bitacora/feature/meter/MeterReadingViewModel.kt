package cl.francisco.bitacora.feature.meter

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.core.ui.SavedDraft
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.schedule.MeterProjection
import cl.francisco.bitacora.domain.usecase.MeterReadingDraft
import cl.francisco.bitacora.domain.usecase.MeterReadingError
import cl.francisco.bitacora.domain.usecase.SaveMeterReading
import cl.francisco.bitacora.domain.usecase.SaveMeterReadingResult
import cl.francisco.bitacora.navigation.MeterReadingDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate
import javax.inject.Inject

/** What the user typed, kept in SavedStateHandle. The value holds digits only. */
@Serializable
data class MeterReadingFields(val value: String = "", val dateEpochDay: Long) {
    val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay)
}

data class MeterReadingUiState(
    val loading: Boolean = true,
    val itemName: String = "",
    val unit: String? = null,
    val fields: MeterReadingFields,
    /** Latest reading of the item, shown as a hint. */
    val last: MeterReading? = null,
    val valueMissing: Boolean = false,
    val errors: Set<MeterReadingError> = emptySet(),
    /** Non-null asks "¿Guardar igual?": the value is lower than this earlier reading (RF-16). */
    val lowerThan: MeterReading? = null,
    val saving: Boolean = false,
    /** Set once saved: the dialog closes. */
    val saved: Boolean = false,
    val today: LocalDate,
)

/** "Actualizar km" (RF-16): a reading without an entry. */
@HiltViewModel
class MeterReadingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    items: ItemRepository,
    readings: MeterReadingRepository,
    private val saveMeterReading: SaveMeterReading,
    private val time: TimeProvider,
) : ViewModel() {

    private val itemId = savedStateHandle.toRoute<MeterReadingDestination>().itemId
    private val draft = SavedDraft(savedStateHandle, KEY_FIELDS, MeterReadingFields.serializer())
    private val fields = MutableStateFlow(draft.get() ?: MeterReadingFields(dateEpochDay = time.today().toEpochDay()))
    private val status = MutableStateFlow(Status())

    private data class Status(
        val valueMissing: Boolean = false,
        val errors: Set<MeterReadingError> = emptySet(),
        val lowerThan: MeterReading? = null,
        val saving: Boolean = false,
        val saved: Boolean = false,
    )

    val uiState: StateFlow<MeterReadingUiState> = combine(
        items.observe(itemId),
        readings.observeByItem(itemId),
        fields,
        status,
    ) { item, itemReadings, current, st ->
        MeterReadingUiState(
            loading = false,
            itemName = item?.name.orEmpty(),
            unit = item?.meterUnit,
            fields = current,
            last = MeterProjection.sorted(itemReadings).lastOrNull(),
            valueMissing = st.valueMissing,
            errors = st.errors,
            lowerThan = st.lowerThan,
            saving = st.saving,
            saved = st.saved,
            today = time.today(),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        MeterReadingUiState(fields = fields.value, today = time.today()),
    )

    /** Keeps digits only, at most 9: a meter never gets near a billion. */
    fun onValueChange(value: String) {
        setFields(fields.value.copy(value = value.filter(Char::isDigit).take(MAX_DIGITS)))
        status.update { it.copy(valueMissing = false, errors = it.errors - MeterReadingError.NEGATIVE_VALUE, lowerThan = null) }
    }

    fun onDateChange(date: LocalDate) {
        setFields(fields.value.copy(dateEpochDay = date.toEpochDay()))
        status.update { it.copy(errors = it.errors - MeterReadingError.FUTURE_DATE, lowerThan = null) }
    }

    fun onSave() = save(allowLower = false)

    /** "Guardar igual" after the warning. */
    fun onSaveAnyway() = save(allowLower = true)

    /** "Corregir": back to the field. */
    fun onFixValue() = status.update { it.copy(lowerThan = null) }

    private fun save(allowLower: Boolean) {
        if (status.value.saving) return
        val current = fields.value
        val value = current.value.toLongOrNull() ?: run {
            status.update { it.copy(valueMissing = true) }
            return
        }
        status.update { it.copy(saving = true, lowerThan = null) }
        viewModelScope.launch {
            val result = saveMeterReading(MeterReadingDraft(itemId, current.date, value, allowLower))
            status.update {
                when (result) {
                    is SaveMeterReadingResult.Saved -> it.copy(saving = false, saved = true)
                    is SaveMeterReadingResult.LowerThanPrevious -> it.copy(saving = false, lowerThan = result.previous)
                    is SaveMeterReadingResult.Invalid -> it.copy(saving = false, errors = result.errors)
                }
            }
        }
    }

    private fun setFields(value: MeterReadingFields) {
        draft.set(value)
        fields.value = value
    }

    private companion object {
        const val KEY_FIELDS = "meterReadingFields"
        const val MAX_DIGITS = 9
    }
}
