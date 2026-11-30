package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import java.time.Instant
import javax.inject.Inject

/** What the category form submits (RF-31). */
data class CategoryDraft(
    /** Null for a new category. */
    val categoryId: Long? = null,
    val name: String,
    val emoji: String,
    val sensitive: Boolean = false,
)

enum class CategoryError { NAME_REQUIRED, NAME_TOO_LONG, DUPLICATE_NAME, EMOJI_REQUIRED, EMOJI_TOO_LONG, NOT_FOUND }

sealed interface SaveCategoryResult {
    data class Saved(val categoryId: Long, val created: Boolean) : SaveCategoryResult

    data class Invalid(val errors: Set<CategoryError>) : SaveCategoryResult
}

/**
 * Creates or edits a category. Names are unique ignoring case and accents; a new one goes last.
 * Editing keeps its place and creation time.
 */
class SaveCategory @Inject constructor(
    private val transaction: TransactionRunner,
    private val categories: CategoryRepository,
) {
    suspend operator fun invoke(draft: CategoryDraft): SaveCategoryResult {
        val fieldErrors = validate(draft)
        if (fieldErrors.isNotEmpty()) return SaveCategoryResult.Invalid(fieldErrors)
        return transaction.inTransaction {
            val previous = draft.categoryId?.let {
                categories.get(it) ?: return@inTransaction SaveCategoryResult.Invalid(setOf(CategoryError.NOT_FOUND))
            }
            val sameName = categories.findByName(draft.name)
            if (sameName != null && sameName.id != previous?.id) {
                return@inTransaction SaveCategoryResult.Invalid(setOf(CategoryError.DUPLICATE_NAME))
            }
            val category = Category(
                id = previous?.id ?: 0,
                name = draft.name.trim(),
                emoji = draft.emoji.trim(),
                isSensitive = draft.sensitive,
                sortOrder = previous?.sortOrder ?: categories.nextSortOrder(),
                createdAt = previous?.createdAt ?: Instant.EPOCH,
            )
            if (previous == null) {
                SaveCategoryResult.Saved(categories.insert(category), created = true)
            } else {
                categories.update(category)
                SaveCategoryResult.Saved(previous.id, created = false)
            }
        }
    }

    internal companion object {
        fun validate(draft: CategoryDraft): Set<CategoryError> = buildSet {
            val name = draft.name.trim()
            if (name.isEmpty()) add(CategoryError.NAME_REQUIRED)
            if (name.codePointCount(0, name.length) > Category.NAME_MAX_LENGTH) add(CategoryError.NAME_TOO_LONG)
            val emoji = draft.emoji.trim()
            if (emoji.isEmpty()) add(CategoryError.EMOJI_REQUIRED)
            if (emoji.length > Category.EMOJI_MAX_LENGTH) add(CategoryError.EMOJI_TOO_LONG)
        }
    }
}

/** Where a new category goes: after the last one. */
internal suspend fun CategoryRepository.nextSortOrder(): Int = (getAll().maxOfOrNull { it.sortOrder } ?: -1) + 1

sealed interface DeleteCategoryResult {
    data object Deleted : DeleteCategoryResult

    /** RF-31: only an empty category can go. */
    data class NotEmpty(val items: Int) : DeleteCategoryResult

    data object NotFound : DeleteCategoryResult
}

/** Deletes a category without items, archived ones included (RF-31). */
class DeleteCategory @Inject constructor(
    private val transaction: TransactionRunner,
    private val categories: CategoryRepository,
) {
    suspend operator fun invoke(categoryId: Long): DeleteCategoryResult = transaction.inTransaction {
        categories.get(categoryId) ?: return@inTransaction DeleteCategoryResult.NotFound
        val items = categories.countItems(categoryId)
        if (items > 0) return@inTransaction DeleteCategoryResult.NotEmpty(items)
        categories.delete(categoryId)
        DeleteCategoryResult.Deleted
    }
}

/** Moves a category one place up or down (RF-31). The order is rewritten as 0, 1, 2… */
class MoveCategory @Inject constructor(
    private val transaction: TransactionRunner,
    private val categories: CategoryRepository,
) {
    /** False when it was already first (up) or last (down). */
    suspend operator fun invoke(categoryId: Long, up: Boolean): Boolean = transaction.inTransaction {
        val ordered = categories.getAll().toMutableList()
        val index = ordered.indexOfFirst { it.id == categoryId }
        val target = if (up) index - 1 else index + 1
        if (index < 0 || target !in ordered.indices) return@inTransaction false
        ordered.add(target, ordered.removeAt(index))
        ordered.forEachIndexed { position, category ->
            if (category.sortOrder != position) categories.update(category.copy(sortOrder = position))
        }
        true
    }
}
