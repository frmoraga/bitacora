package cl.francisco.bitacora.core.ui

import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * A form draft stored as JSON in [SavedStateHandle], so it survives rotation and process death
 * (CLAUDE.md convention 4).
 */
class SavedDraft<T>(
    private val handle: SavedStateHandle,
    private val key: String,
    private val serializer: KSerializer<T>,
) {
    fun get(): T? = handle.get<String>(key)?.let { json ->
        runCatching { JSON.decodeFromString(serializer, json) }.getOrNull()
    }

    fun set(value: T) {
        handle[key] = JSON.encodeToString(serializer, value)
    }

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
