package cl.francisco.bitacora.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalTime

/**
 * Each store is written at most once: on a Windows test host DataStore's Android file move
 * (File.renameTo) cannot replace an existing file, which a phone does without trouble.
 */
class DataStoreSettingsRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private fun newStore(): DataStore<Preferences> {
        val dir = folder.newFolder()
        return PreferenceDataStoreFactory.create(scope = scope) { dir.resolve("settings.preferences_pb") }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `empty store gives the spec defaults`() = runTest {
        val settings = DataStoreSettingsRepository(newStore()).current()
        assertEquals(AppSettings(), settings)
        assertEquals(LocalTime.of(9, 0), settings.notifyTime)
        assertEquals(7, settings.overdueRepeatDays)
        assertEquals(7, settings.defaultAdvanceDays)
        assertEquals(ThemeMode.SYSTEM, settings.theme)
        assertEquals(true, settings.dynamicColor)
    }

    @Test
    fun `updates round trip`() = runTest {
        val repository = DataStoreSettingsRepository(newStore())
        val backup = Instant.parse("2026-11-19T12:00:00Z")
        repository.update {
            it.copy(
                notifyTime = LocalTime.of(20, 15),
                overdueRepeatDays = 0,
                defaultAdvanceDays = 14,
                biometricLock = true,
                secureScreen = true,
                theme = ThemeMode.DARK,
                dynamicColor = false,
                lastBackupAt = backup,
                lastFilesCleanupOn = java.time.LocalDate.of(2026, 11, 19),
            )
        }
        val settings = repository.current()
        assertEquals(java.time.LocalDate.of(2026, 11, 19), settings.lastFilesCleanupOn)
        assertEquals(LocalTime.of(20, 15), settings.notifyTime)
        assertEquals(0, settings.overdueRepeatDays)
        assertEquals(14, settings.defaultAdvanceDays)
        assertEquals(true, settings.biometricLock)
        assertEquals(true, settings.secureScreen)
        assertEquals(ThemeMode.DARK, settings.theme)
        assertEquals(false, settings.dynamicColor)
        assertEquals(backup, settings.lastBackupAt)
    }

    @Test
    fun `notify time stays between 06 00 and 21 00`() = runTest {
        val early = DataStoreSettingsRepository(newStore())
        early.update { it.copy(notifyTime = LocalTime.of(5, 0)) }
        assertEquals(LocalTime.of(6, 0), early.current().notifyTime)

        val late = DataStoreSettingsRepository(newStore())
        late.update { it.copy(notifyTime = LocalTime.of(22, 30)) }
        assertEquals(LocalTime.of(21, 0), late.current().notifyTime)
    }

    @Test
    fun `unknown stored values fall back to defaults`() = runTest {
        val store = newStore()
        store.edit {
            it[DataStoreSettingsRepository.THEME] = "PURPLE"
            it[DataStoreSettingsRepository.NOTIFY_TIME] = "nine"
        }
        val settings = DataStoreSettingsRepository(store).current()
        assertEquals(ThemeMode.SYSTEM, settings.theme)
        assertEquals(LocalTime.of(9, 0), settings.notifyTime)
    }
}
