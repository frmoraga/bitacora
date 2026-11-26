package cl.francisco.bitacora.domain.model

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
