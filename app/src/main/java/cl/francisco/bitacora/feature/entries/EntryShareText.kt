package cl.francisco.bitacora.feature.entries

import android.content.res.Resources
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.ui.clp
import cl.francisco.bitacora.core.ui.meterFieldLabel
import cl.francisco.bitacora.core.ui.meterText

/**
 * Plain text to share an entry (RF-11):
 *
 * ```
 * 🚿 Filtro de ducha: Cambio de filtro
 * 19-11-2026
 * Detalle: Marca Aqua
 * Costo: $12.990
 * Kilometraje: 45.400 km
 * ```
 */
fun Resources.entryShareText(details: EntryDetails): String {
    val entry = details.entry
    val lines = buildList {
        add(getString(R.string.share_entry_heading, details.itemEmoji, details.itemName, details.taskName))
        add(BitacoraFormats.shortDate(entry.date))
        entry.description?.let { add(getString(R.string.format_label_value, getString(R.string.entry_field_description), it)) }
        entry.outcome?.let { add(getString(R.string.format_label_value, getString(R.string.entry_field_outcome), it)) }
        entry.place?.let { add(getString(R.string.format_label_value, getString(R.string.entry_field_place), it)) }
        entry.costClp?.let { add(getString(R.string.format_label_value, getString(R.string.entry_field_cost), clp(it))) }
        details.meter?.let {
            add(getString(R.string.format_label_value, meterFieldLabel(details.meterUnit), meterText(it, details.meterUnit)))
        }
    }
    return lines.joinToString("\n")
}
