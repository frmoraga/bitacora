package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.HistoryEntry
import cl.francisco.bitacora.domain.model.HistoryMonth
import cl.francisco.bitacora.domain.repository.EntryRepository
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth
import javax.inject.Inject

/** The global history (RF-21) and its search (RF-22). */
class ObserveHistory @Inject constructor(private val entries: EntryRepository) {

    /**
     * Every entry newest first, archived items included. A non-blank [query] keeps those whose
     * item, task, detail, outcome or place contain it, ignoring case and accents: "medico" finds
     * "Médico".
     */
    operator fun invoke(query: String): Flow<List<HistoryEntry>> = entries.observeHistory(query)

    companion object {
        /** The filter chips: categories with entries in [entries], plus the chosen one (SPEC §16). */
        fun chipCategories(entries: List<HistoryEntry>, categories: List<Category>, selected: Long?): List<Category> {
            val used = entries.mapTo(HashSet()) { it.categoryId }
            return categories.filter { it.id in used || it.id == selected }
        }

        /** Filters by category and item (null means all) and groups by month, keeping the order. */
        fun months(entries: List<HistoryEntry>, categoryId: Long?, itemId: Long?): List<HistoryMonth> =
            entries
                .filter { categoryId == null || it.categoryId == categoryId }
                .filter { itemId == null || it.entry.itemId == itemId }
                .groupBy { YearMonth.from(it.entry.date) }
                .map { (month, inMonth) -> HistoryMonth(month, inMonth) }
    }
}
