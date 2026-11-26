package cl.francisco.bitacora.core.ui

import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** UI texts of SPEC §5.10 with the real Spanish resources and plurals. */
@RunWith(AndroidJUnit4::class)
class FormattingTest {

    private val resources: Resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private val today = d("19-11-2026")

    private fun relative(date: String) = resources.relativeDate(d(date), today)

    @Test
    fun `relative dates in Spanish`() {
        assertEquals("hoy", relative("19-11-2026"))
        assertEquals("mañana", relative("20-11-2026"))
        assertEquals("ayer", relative("18-11-2026"))
        assertEquals("en 3 días", relative("22-11-2026"))
        assertEquals("hace 1 mes", relative("19-10-2026"))
        assertEquals("hace 2 meses", relative("19-09-2026"))
        assertEquals("hace 4 meses", relative("19-07-2026"))
        assertEquals("en 1 año", relative("19-11-2027"))
        assertEquals("hace 3 años", relative("01-01-2023"))
    }

    @Test
    fun `date with relative and pesos`() {
        assertEquals("01-12-2026 · en 12 días", resources.dateWithRelative(d("01-12-2026"), today))
        assertEquals("$42.990", resources.clp(42_990))
        assertEquals("$0", resources.clp(0))
    }

    @Test
    fun `thousands separators go every three digits from the right`() {
        assertEquals(emptyList<Int>(), ThousandsSeparatorOutput.separatorIndexes(3))
        assertEquals(listOf(1), ThousandsSeparatorOutput.separatorIndexes(4))
        assertEquals(listOf(2), ThousandsSeparatorOutput.separatorIndexes(5))
        assertEquals(listOf(4, 1), ThousandsSeparatorOutput.separatorIndexes(7))
        assertEquals(listOf(6, 3), ThousandsSeparatorOutput.separatorIndexes(9))
    }

    @Test
    fun `file sizes in KB below a megabyte and MB with one decimal from there`() {
        assertEquals("1 KB", resources.fileSizeText(10))
        assertEquals("840 KB", resources.fileSizeText(840L * 1024))
        assertEquals("1.024 KB", resources.fileSizeText(1024L * 1024 - 1))
        assertEquals("2,4 MB", resources.fileSizeText((2.4 * 1024 * 1024).toLong()))
        assertEquals("20 MB", resources.fileSizeText(20L * 1024 * 1024))
    }
}
