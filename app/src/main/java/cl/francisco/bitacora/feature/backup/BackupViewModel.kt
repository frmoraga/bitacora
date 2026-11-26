package cl.francisco.bitacora.feature.backup

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import cl.francisco.bitacora.core.backup.BackupCheck
import cl.francisco.bitacora.core.backup.BackupExporter
import cl.francisco.bitacora.core.backup.BackupFormat
import cl.francisco.bitacora.core.backup.BackupImporter
import cl.francisco.bitacora.core.backup.ExportResult
import cl.francisco.bitacora.core.backup.ImportBackupResult
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.BackupSummary
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.navigation.BackupDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class BackupWork { EXPORTING, IMPORTING }

/** What happened, shown once in a snackbar. */
sealed interface BackupMessage {
    data object Exported : BackupMessage

    data object ExportFailed : BackupMessage

    data class Imported(val summary: BackupSummary) : BackupMessage

    data object NewerVersion : BackupMessage

    data object NotABackup : BackupMessage

    data object Damaged : BackupMessage
}

data class BackupUiState(
    val lastBackupAt: Instant? = null,
    val working: BackupWork? = null,
    /** Non-null asks "Esto reemplaza todos tus datos actuales" with what the backup has. */
    val pendingImport: BackupSummary? = null,
    val message: BackupMessage? = null,
    /** True once when opened from the notice of Upcoming: the screen opens the file picker. */
    val startExport: Boolean = false,
    val suggestedFileName: String,
    val today: LocalDate,
    val zone: ZoneId,
)

/** Export and import of the .zip backup (RF-27, RF-28, SPEC §11). */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    settings: SettingsRepository,
    private val exporter: BackupExporter,
    private val importer: BackupImporter,
    private val time: TimeProvider,
) : ViewModel() {

    private val autoExport = savedStateHandle.toRoute<BackupDestination>().export
    private val autoExportDone = savedStateHandle.getStateFlow(KEY_AUTO_EXPORT_DONE, false)
    private val status = MutableStateFlow(Status())
    private var pendingUri: Uri? = null

    private data class Status(
        val working: BackupWork? = null,
        val pendingImport: BackupSummary? = null,
        val message: BackupMessage? = null,
    )

    val uiState: StateFlow<BackupUiState> = combine(settings.settings, status, autoExportDone) { current, st, done ->
        BackupUiState(
            lastBackupAt = current.lastBackupAt,
            working = st.working,
            pendingImport = st.pendingImport,
            message = st.message,
            startExport = autoExport && !done,
            suggestedFileName = BackupFormat.fileName(time.today()),
            today = time.today(),
            zone = time.zone(),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        BackupUiState(suggestedFileName = BackupFormat.fileName(time.today()), today = time.today(), zone = time.zone()),
    )

    /** The picker opened from the notice of Upcoming: not again after a rotation. */
    fun onAutoExportStarted() {
        savedStateHandle[KEY_AUTO_EXPORT_DONE] = true
    }

    fun onExportTo(target: Uri) {
        if (status.value.working != null) return
        status.update { it.copy(working = BackupWork.EXPORTING) }
        viewModelScope.launch {
            val message = when (exporter.export(target)) {
                is ExportResult.Exported -> BackupMessage.Exported
                ExportResult.Failed -> BackupMessage.ExportFailed
            }
            status.update { it.copy(working = null, message = message) }
        }
    }

    /** Reads the manifest first: only a backup this version understands is offered (SPEC §11, step 1). */
    fun onImportPicked(source: Uri) {
        if (status.value.working != null) return
        viewModelScope.launch {
            when (val check = importer.check(source)) {
                is BackupCheck.Ready -> {
                    pendingUri = source
                    status.update { it.copy(pendingImport = check.summary) }
                }
                BackupCheck.NewerVersion -> status.update { it.copy(message = BackupMessage.NewerVersion) }
                BackupCheck.NotABackup -> status.update { it.copy(message = BackupMessage.NotABackup) }
            }
        }
    }

    fun onConfirmImport() {
        val source = pendingUri ?: return
        pendingUri = null
        status.update { it.copy(pendingImport = null, working = BackupWork.IMPORTING) }
        viewModelScope.launch {
            val message = when (val result = importer.restore(source)) {
                is ImportBackupResult.Restored -> BackupMessage.Imported(result.summary)
                ImportBackupResult.NewerVersion -> BackupMessage.NewerVersion
                ImportBackupResult.NotABackup -> BackupMessage.NotABackup
                ImportBackupResult.Damaged -> BackupMessage.Damaged
            }
            status.update { it.copy(working = null, message = message) }
        }
    }

    fun onCancelImport() {
        pendingUri = null
        status.update { it.copy(pendingImport = null) }
    }

    fun onMessageShown() = status.update { it.copy(message = null) }

    private companion object {
        const val KEY_AUTO_EXPORT_DONE = "backupAutoExportDone"
    }
}
