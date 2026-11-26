package cl.francisco.bitacora.domain.repository

import cl.francisco.bitacora.domain.model.AppSettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun current(): AppSettings

    /** Applies [transform] atomically to the stored settings. */
    suspend fun update(transform: (AppSettings) -> AppSettings)
}
