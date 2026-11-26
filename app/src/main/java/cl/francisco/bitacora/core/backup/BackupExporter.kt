package cl.francisco.bitacora.core.backup

import android.content.Context
import android.net.Uri
import cl.francisco.bitacora.BuildConfig
import cl.francisco.bitacora.core.database.BitacoraDatabase
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.BackupSummary
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.usecase.ReadBackupSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ExportResult {
    data class Exported(val summary: BackupSummary) : ExportResult

    data object Failed : ExportResult
}

/**
 * "Exportar" (RF-27, SPEC §11): every table and attachment into a .zip the user places with the
 * system picker, Google Drive included. Then `last_backup_at` records it.
 */
@Singleton
class BackupExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val readSnapshot: ReadBackupSnapshot,
    private val storage: AttachmentStorage,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
) {
    suspend fun export(target: Uri): ExportResult = withContext(Dispatchers.IO) {
        try {
            val output = context.contentResolver.openOutputStream(target) ?: return@withContext ExportResult.Failed
            export(output)
        } catch (_: IOException) {
            ExportResult.Failed
        } catch (_: SecurityException) {
            ExportResult.Failed
        }
    }

    /** Writes the zip to [output] and closes it. */
    suspend fun export(output: OutputStream): ExportResult = withContext(Dispatchers.IO) {
        val snapshot = readSnapshot()
        val exportedAt = time.now()
        val manifest = BackupFormat.manifest(snapshot, BitacoraDatabase.VERSION, BuildConfig.VERSION_NAME, exportedAt)
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.putText(BackupFormat.MANIFEST, BackupFormat.json.encodeToString(BackupManifest.serializer(), manifest))
            zip.putText(BackupFormat.DATA, BackupFormat.json.encodeToString(BackupData.serializer(), BackupFormat.toData(snapshot)))
            // A row whose file is already missing stays a row: the import shows it as unavailable.
            snapshot.attachments.map { storage.file(it.fileName) }.filter { it.exists() }.forEach { file ->
                zip.putNextEntry(ZipEntry(BackupFormat.ATTACHMENTS + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        settings.update { it.copy(lastBackupAt = exportedAt) }
        ExportResult.Exported(manifest.summary())
    }

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray())
        closeEntry()
    }
}
