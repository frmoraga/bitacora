package cl.francisco.bitacora.core.time

import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class BitacoraFormatsTest {

    @Test
    fun `short dates use dashes`() {
        assertEquals("19-05-2027", BitacoraFormats.shortDate(d("19-05-2027")))
        assertEquals("01-12-2026", BitacoraFormats.shortDate(d("01-12-2026")))
    }

    @Test
    fun `times use 24 hours`() {
        assertEquals("15:30", BitacoraFormats.time(LocalTime.of(15, 30)))
        assertEquals("09:00", BitacoraFormats.time(LocalTime.of(9, 0)))
    }

    @Test
    fun `numbers use a dot as thousands separator`() {
        assertEquals("45.400", BitacoraFormats.number(45_400))
        assertEquals("42.990", BitacoraFormats.number(42_990))
        assertEquals("999.999.999", BitacoraFormats.number(999_999_999))
        assertEquals("600", BitacoraFormats.number(600))
    }
}
