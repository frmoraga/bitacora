package cl.francisco.bitacora.feature.entries

import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.testutil.d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EntrySuggestionsTest {

    private val control = Task(id = 1, itemId = 1, name = "Control", advanceDays = 7)
    private val cleaning = Task(id = 2, itemId = 1, name = "Limpieza dental", advanceDays = 7)
    private val xray = Task(id = 3, itemId = 1, name = "Radiografía", advanceDays = 7)
    private val tasks = listOf(control, cleaning, xray)
    private val entries = listOf(
        Entry(id = 10, itemId = 1, taskId = 1, date = d("01-03-2026"), place = "Clínica Dávila", costClp = 30_000),
        Entry(id = 11, itemId = 1, taskId = 2, date = d("01-09-2026")),
        Entry(id = 12, itemId = 1, taskId = 1, date = d("01-06-2026"), place = "Consulta Dra. Pérez"),
    )

    @Test
    fun `task suggestions show the most recently used first`() {
        assertEquals(listOf("Limpieza dental", "Control", "Radiografía"), EntrySuggestions.tasks("", tasks, entries))
    }

    @Test
    fun `task suggestions filter ignoring case and accents and skip the exact match`() {
        assertEquals(listOf("Radiografía"), EntrySuggestions.tasks("RADIO", tasks, entries))
        assertEquals(emptyList<String>(), EntrySuggestions.tasks("control", tasks, entries))
    }

    @Test
    fun `place suggestions filter ignoring accents`() {
        val places = listOf("Consulta Dra. Pérez", "Clínica Dávila", "Taller Ñuñoa")
        assertEquals(listOf("Clínica Dávila"), EntrySuggestions.places("davila", places))
        assertEquals(places, EntrySuggestions.places("", places))
        assertEquals(emptyList<String>(), EntrySuggestions.places("taller ñuñoa", places))
    }

    @Test
    fun `same as last time uses the task's latest entry with place or cost`() {
        val last = EntrySuggestions.lastValues(control, entries, editingEntryId = null)
        assertEquals(EntrySuggestions.LastValues("Consulta Dra. Pérez", null), last)

        // While editing the latest entry, the one before it is used.
        assertEquals(
            EntrySuggestions.LastValues("Clínica Dávila", 30_000),
            EntrySuggestions.lastValues(control, entries, editingEntryId = 12),
        )
        assertNull(EntrySuggestions.lastValues(cleaning, entries, editingEntryId = null))
        assertNull(EntrySuggestions.lastValues(null, entries, editingEntryId = null))
    }

    @Test
    fun `matching task ignores case and accents`() {
        assertEquals(xray, EntrySuggestions.matchingTask("radiografia", tasks))
        assertNull(EntrySuggestions.matchingTask("radio", tasks))
        assertNull(EntrySuggestions.matchingTask("  ", tasks))
    }
}
