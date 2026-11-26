package cl.francisco.bitacora.domain.text

import java.text.Normalizer
import java.util.Locale

/**
 * Normalized text for search and uniqueness (SPEC §5.10): NFD, strip diacritics, lowercase with
 * [Locale.ROOT] and trim. "Médico" and "MEDICO" both become "medico".
 */
object TextNormalizer {
    private val DIACRITICS = Regex("\\p{Mn}+")

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase(Locale.ROOT)
            .trim()

    /** Normalizes and joins the non-blank parts with a space, for `search_norm` columns. */
    fun normalizeAll(vararg parts: String?): String =
        parts.filterNotNull()
            .map(::normalize)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
}
