package cl.francisco.bitacora.core.backup

import android.content.Context
import android.net.Uri
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.notifications.DailyCheckScheduler
import cl.francisco.bitacora.domain.model.BackupSnapshot
import cl.francisco.bitacora.domain.model.BackupSummary
import cl.francisco.bitacora.domain.usecase.RestoreBackup
import cl.francisco.bitacora.domain.usecase.RestoreResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.format.DateTimeParseException
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed interface BackupCheck {
    /** A backup this version can import: ask with its summary first. */
    data class Ready(val summary: BackupSummary) : BackupCheck

    /** "Este respaldo es de una versión más nueva de Bitácora". */
    data object NewerVersion : BackupCheck

    data object NotABackup : BackupCheck
}

sealed interface ImportBackupResult {
    data class Restored(val summary: BackupSummary) : ImportBackupResult

    data object NewerVersion : ImportBackupResult

    data object NotABackup : ImportBackupResult

    /** Paths outside the backup, unreadable data or broken references: nothing changed. */
    data object Damaged : ImportBackupResult
}

/**
 * "Importar" (RF-28, SPEC §11): [check] reads the manifest for the confirmation; [restore]
 * extracts to `cache/import/`, rejects anything that is not the backup's own files (zip slip),
 * replaces every row in one transaction and then the attachments folder.
 */
@Singleton
class BackupImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val restoreBackup: RestoreBackup,
    private val storage: AttachmentStorage,
    private val dailyCheck: DailyCheckScheduler,
) {
    private val workDirectory: File get() = File(context.cacheDir, WORK_DIRECTORY)

    suspend fun check(source: Uri): BackupCheck = check { context.contentResolver.openInputStream(source) }

    suspend fun check(open: () -> InputStream?): BackupCheck = withContext(Dispatchers.IO) {
        val manifest = try {
            open()?.use(::findManifest)
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        manifest?.let(::check) ?: BackupCheck.NotABackup
    }

    suspend fun restore(source: Uri): ImportBackupResult = restore { context.contentResolver.openInputStream(source) }

    suspend fun restore(open: () -> InputStream?): ImportBackupResult = withContext(Dispatchers.IO) {
        val directory = workDirectory.apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            restoreFrom(open, directory)
        } finally {
            directory.deleteRecursively()
        }
    }

    private suspend fun restoreFrom(open: () -> InputStream?, directory: File): ImportBackupResult {
        val extracted = try {
            open()?.use { extract(it, directory) } ?: return ImportBackupResult.NotABackup
        } catch (_: IOException) {
            // Includes the ZipException Android 14+ throws itself for ".." or absolute names.
            return ImportBackupResult.Damaged
        }
        if (!extracted) return ImportBackupResult.Damaged

        val manifestFile = File(directory, BackupFormat.MANIFEST)
        if (!manifestFile.exists()) return ImportBackupResult.NotABackup
        val manifest = parse { BackupFormat.json.decodeFromString(BackupManifest.serializer(), manifestFile.readText()) }
            ?: return ImportBackupResult.NotABackup
        val summary = when (val check = check(manifest)) {
            is BackupCheck.Ready -> check.summary
            BackupCheck.NewerVersion -> return ImportBackupResult.NewerVersion
            BackupCheck.NotABackup -> return ImportBackupResult.NotABackup
        }

        val dataFile = File(directory, BackupFormat.DATA)
        if (!dataFile.exists()) return ImportBackupResult.Damaged
        val snapshot: BackupSnapshot = parse {
            BackupFormat.toSnapshot(BackupFormat.json.decodeFromString(BackupData.serializer(), dataFile.readText()))
        } ?: return ImportBackupResult.Damaged

        if (restoreBackup(snapshot) is RestoreResult.Invalid) return ImportBackupResult.Damaged
        storage.replaceAll(File(directory, ATTACHMENTS_DIRECTORY), snapshot.attachments.map { it.fileName }.toSet())
        dailyCheck.ensureScheduled(replace = false)
        return ImportBackupResult.Restored(summary)
    }

    private fun check(manifest: BackupManifest): BackupCheck = when {
        manifest.format != BackupFormat.FORMAT -> BackupCheck.NotABackup
        manifest.formatVersion > BackupFormat.FORMAT_VERSION -> BackupCheck.NewerVersion
        else -> parse { BackupCheck.Ready(manifest.summary()) } ?: BackupCheck.NotABackup
    }

    /** The manifest without extracting anything else. Null when the zip has none. */
    private fun findManifest(input: InputStream): BackupManifest? {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return null
                if (entry.name == BackupFormat.MANIFEST) {
                    return BackupFormat.json.decodeFromString(BackupManifest.serializer(), zip.readBytes().decodeToString())
                }
            }
        }
    }

    /**
     * Only `manifest.json`, `data.json` and `attachments/<plain name>` are written, inside
     * [directory]. Any other path (with "..", absolute, nested) makes the whole backup invalid.
     */
    private fun extract(input: InputStream, directory: File): Boolean {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return true
                val name = entry.name
                val target = when {
                    entry.isDirectory -> if (name == BackupFormat.ATTACHMENTS) null else return false
                    name == BackupFormat.MANIFEST || name == BackupFormat.DATA -> File(directory, name)
                    name.startsWith(BackupFormat.ATTACHMENTS) &&
                        BackupSnapshot.isPlainFileName(name.removePrefix(BackupFormat.ATTACHMENTS)) ->
                        File(File(directory, ATTACHMENTS_DIRECTORY), name.removePrefix(BackupFormat.ATTACHMENTS))
                    else -> return false
                }
                if (target != null) {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }

    /** Malformed JSON, dates or names mean a damaged backup, never a crash. */
    private inline fun <T> parse(block: () -> T): T? = try {
        block()
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DateTimeParseException) {
        null
    }

    private companion object {
        const val WORK_DIRECTORY = "import"
        const val ATTACHMENTS_DIRECTORY = "attachments"
    }
}
