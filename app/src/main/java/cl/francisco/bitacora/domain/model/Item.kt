package cl.francisco.bitacora.domain.model

import java.time.Instant

/** The thing, place or service being tracked: the car, the shower filter, the dentist. */
data class Item(
    val id: Long = 0,
    val categoryId: Long,
    val name: String,
    /** Null means "use the category emoji". */
    val emoji: String? = null,
    val notes: String? = null,
    /** Null means the item has no meter; otherwise "km", "h" or free text up to 10 characters. */
    val meterUnit: String? = null,
    val archived: Boolean = false,
    val createdAt: Instant = Instant.EPOCH,
    val updatedAt: Instant = Instant.EPOCH,
) {
    val hasMeter: Boolean get() = meterUnit != null

    companion object {
        const val NAME_MAX_LENGTH = 60
        const val METER_UNIT_MAX_LENGTH = 10
        const val METER_KM = "km"
        const val METER_HOURS = "h"
    }
}
