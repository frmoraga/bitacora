package cl.francisco.bitacora.domain.model

import cl.francisco.bitacora.domain.text.TextNormalizer
import java.time.Instant

/** Groups items. Sensitive categories hide their details on the lock screen and in the widget. */
data class Category(
    val id: Long = 0,
    val name: String,
    val emoji: String,
    val isSensitive: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    companion object {
        const val NAME_MAX_LENGTH = 30

        /** Long enough for any single emoji, including family and flag sequences. */
        const val EMOJI_MAX_LENGTH = 16
    }
}

/**
 * A category the app proposes (SPEC §13): seeded on install, offered again in Categories when
 * missing, and created by a template that needs it.
 */
data class CategorySuggestion(val name: String, val emoji: String, val isSensitive: Boolean = false) {
    /** Same name as [category], ignoring case and accents. */
    fun matches(category: Category): Boolean = TextNormalizer.normalize(category.name) == TextNormalizer.normalize(name)

    fun isMissingFrom(categories: List<Category>): Boolean = categories.none(::matches)
}
