package cl.francisco.bitacora.domain.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun `removes accents and lowercases`() {
        assertEquals("medico", TextNormalizer.normalize("Médico"))
        assertEquals("medico", TextNormalizer.normalize("MEDICO"))
    }

    @Test
    fun `handles enie, uppercase accents and surrounding spaces`() {
        assertEquals("nandu", TextNormalizer.normalize("  ÑANDÚ "))
    }

    @Test
    fun `keeps inner spaces and plain text`() {
        assertEquals("cambio de aceite", TextNormalizer.normalize("Cambio de Aceite"))
    }

    @Test
    fun `normalizeAll joins non blank parts`() {
        assertEquals(
            "limpieza clinica davila",
            TextNormalizer.normalizeAll("Limpieza", null, "  ", "Clínica Dávila"),
        )
        assertEquals("", TextNormalizer.normalizeAll(null, null))
    }
}
