package cl.francisco.bitacora.domain.model

import java.time.YearMonth

/** An entry as the global history shows it (RF-21). */
data class HistoryEntry(
    val entry: Entry,
    val itemName: String,
    /** The item's emoji or, without one, its category's. */
    val emoji: String,
    val categoryId: Long,
    val taskName: String,
    val attachmentCount: Int,
) {
    val hasAttachments: Boolean get() = attachmentCount > 0

    /** First line of the detail or, without one, of the outcome. */
    val summary: String?
        get() = listOfNotNull(entry.description, entry.outcome)
            .firstNotNullOfOrNull { text -> text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } }
}

/** The entries of one month, newest first ("noviembre 2026"). */
data class HistoryMonth(val month: YearMonth, val entries: List<HistoryEntry>)

/** RF-23: what an item cost this year and since its first entry, in pesos. */
data class ItemSpending(val thisYear: Long, val total: Long)
