package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import java.time.Instant
import javax.inject.Inject

/** What the item form submits (RF-01). */
data class ItemDraft(
    /** Null for a new item. */
    val itemId: Long? = null,
    val categoryId: Long?,
    val name: String,
    /** Blank means "use the category emoji". */
    val emoji: String? = null,
    val notes: String? = null,
    /** Null: no meter. Otherwise "km", "h" or free text up to 10 characters. */
    val meterUnit: String? = null,
)

enum class ItemError {
    NAME_REQUIRED,
    NAME_TOO_LONG,
    CATEGORY_REQUIRED,
    EMOJI_TOO_LONG,
    ITEM_NOT_FOUND,
    METER_UNIT_REQUIRED,
    METER_UNIT_TOO_LONG,

    /** The item has readings: its unit can no longer change (RF-01), nor can the meter go away. */
    METER_UNIT_LOCKED,

    /** Removing the meter while a task still repeats by it. */
    METER_IN_USE,
}

sealed interface SaveItemResult {
    data class Saved(val itemId: Long, val created: Boolean) : SaveItemResult

    data class Invalid(val errors: Set<ItemError>) : SaveItemResult
}

/** Creates or edits an item. Editing keeps its archived flag and creation time. */
class SaveItem @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val readings: MeterReadingRepository,
) {
    suspend operator fun invoke(draft: ItemDraft): SaveItemResult {
        val fieldErrors = validate(draft)
        if (fieldErrors.isNotEmpty()) return SaveItemResult.Invalid(fieldErrors)
        val categoryId = checkNotNull(draft.categoryId)
        val meterUnit = draft.meterUnit?.trim()

        return transaction.inTransaction {
            if (categories.get(categoryId) == null) {
                return@inTransaction SaveItemResult.Invalid(setOf(ItemError.CATEGORY_REQUIRED))
            }
            val previous = draft.itemId?.let {
                items.get(it) ?: return@inTransaction SaveItemResult.Invalid(setOf(ItemError.ITEM_NOT_FOUND))
            }
            if (previous != null && previous.meterUnit != meterUnit) {
                meterChangeError(previous.id, meterUnit)?.let { return@inTransaction SaveItemResult.Invalid(setOf(it)) }
            }
            val item = Item(
                id = previous?.id ?: 0,
                categoryId = categoryId,
                name = draft.name.trim(),
                emoji = draft.emoji.cleaned(),
                notes = draft.notes.cleaned(),
                meterUnit = meterUnit,
                archived = previous?.archived ?: false,
                createdAt = previous?.createdAt ?: Instant.EPOCH,
            )
            if (previous == null) {
                SaveItemResult.Saved(itemId = items.insert(item), created = true)
            } else {
                items.update(item)
                SaveItemResult.Saved(itemId = previous.id, created = false)
            }
        }
    }

    /** Why the meter of an existing item cannot change to [newUnit], if it cannot. */
    private suspend fun meterChangeError(itemId: Long, newUnit: String?): ItemError? = when {
        readings.getByItem(itemId).isNotEmpty() -> ItemError.METER_UNIT_LOCKED
        newUnit == null && tasks.getByItem(itemId).any { it.recurrence.meter != null } -> ItemError.METER_IN_USE
        else -> null
    }

    internal companion object {
        /** Long enough for any single emoji, including family and flag sequences. */
        const val EMOJI_MAX_LENGTH = 16

        fun validate(draft: ItemDraft): Set<ItemError> = buildSet {
            val name = draft.name.trim()
            if (name.isEmpty()) add(ItemError.NAME_REQUIRED)
            if (name.codePointCount(0, name.length) > Item.NAME_MAX_LENGTH) add(ItemError.NAME_TOO_LONG)
            if (draft.categoryId == null) add(ItemError.CATEGORY_REQUIRED)
            if ((draft.emoji?.trim()?.length ?: 0) > EMOJI_MAX_LENGTH) add(ItemError.EMOJI_TOO_LONG)
            val unit = draft.meterUnit?.trim()
            if (unit != null) {
                if (unit.isEmpty()) add(ItemError.METER_UNIT_REQUIRED)
                if (unit.codePointCount(0, unit.length) > Item.METER_UNIT_MAX_LENGTH) add(ItemError.METER_UNIT_TOO_LONG)
            }
        }
    }
}
