package cl.francisco.bitacora.core.time

import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeDateTest {

    private val today = d("19-11-2026")

    private fun between(date: String) = RelativeDate.between(today, d(date))

    @Test
    fun `today, tomorrow and yesterday`() {
        assertEquals(RelativeDate.Today, between("19-11-2026"))
        assertEquals(RelativeDate.Tomorrow, between("20-11-2026"))
        assertEquals(RelativeDate.Yesterday, between("18-11-2026"))
    }

    @Test
    fun `days under 30`() {
        assertEquals(RelativeDate.Days(3, past = false), between("22-11-2026"))
        assertEquals(RelativeDate.Days(12, past = false), between("01-12-2026"))
        assertEquals(RelativeDate.Days(29, past = true), between("21-10-2026"))
    }

    @Test
    fun `months from 30 days`() {
        assertEquals(RelativeDate.Months(1, past = true), between("20-10-2026"))
        assertEquals(RelativeDate.Months(4, past = true), between("19-07-2026"))
        assertEquals(RelativeDate.Months(2, past = false), between("20-01-2027"))
        assertEquals(RelativeDate.Months(11, past = true), between("20-11-2025"))
    }

    @Test
    fun `years from twelve months`() {
        assertEquals(RelativeDate.Years(1, past = true), between("19-11-2025"))
        assertEquals(RelativeDate.Years(2, past = false), between("19-05-2029"))
    }
}
