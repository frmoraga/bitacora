package cl.francisco.bitacora.core.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where attachment files live (SPEC §10), all private to the app:
 *
 * - `files/attachments/`: saved attachments, one per row, named `UUID.jpg` or `UUID.pdf`.
 * - `files/attachments-pending/`: processed when picked, until the entry is saved.
 * - `cache/camera/`: photos the camera app writes, shared with it through FileProvider.
 * - `cache/pdf-thumbnails/`: first page of each PDF.
 *
 * File ages use the file system clock, the same one that stamps `lastModified`.
 */
@Singleton
class AttachmentStorage(
    private val context: Context,
    private val clock: () -> Long,
) : AttachmentFiles {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context, System::currentTimeMillis)

    val directory: File get() = File(context.filesDir, DIRECTORY_NAME)
    val pendingDirectory: File get() = File(context.filesDir, PENDING_DIRECTORY_NAME)
    val cameraDirectory: File get() = File(context.cacheDir, CAMERA_DIRECTORY_NAME)

    /** A saved attachment. */
    fun file(fileName: String): File = File(directory, plain(fileName))

    /** A processed file that waits for its entry to be saved. */
    fun pendingFile(fileName: String): File = File(pendingDirectory, plain(fileName))

    /** A new internal name, `UUID.jpg` or `UUID.pdf`. */
    fun newFileName(extension: String): String = "${UUID.randomUUID()}.$extension"

    /** Where the camera app writes the next photo. */
    fun newCameraFile(): File = File(cameraDirectory.apply { mkdirs() }, newFileName("jpg"))

    /** Content URI of a file under these folders, readable by other apps only when granted. */
    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    override suspend fun commit(fileNames: Collection<String>) = io {
        directory.mkdirs()
        fileNames.filter(::isPlain).forEach { name ->
            val target = file(name)
            if (move(pendingFile(name), target)) {
                // A fresh date keeps the orphan cleanup away while the row is being inserted.
                target.setLastModified(clock())
            }
        }
    }

    override suspend fun rollback(fileNames: Collection<String>) = io {
        pendingDirectory.mkdirs()
        fileNames.filter(::isPlain).forEach { name -> move(file(name), pendingFile(name)) }
    }

    override suspend fun delete(fileNames: Collection<String>) = io {
        fileNames.filter(::isPlain).forEach { name ->
            val saved = file(name)
            saved.delete()
            PdfThumbnails.cacheFileFor(context.cacheDir, saved).delete()
        }
    }

    override suspend fun discardPending(fileNames: Collection<String>) = io {
        fileNames.filter(::isPlain).forEach { pendingFile(it).delete() }
    }

    override suspend fun cleanUp(referenced: Set<String>): Int = withContext(Dispatchers.IO) {
        val now = clock()
        val orphans = files(directory).filter { it.name !in referenced && now - it.lastModified() > ORPHAN_GRACE_MILLIS }
        val stale = (files(pendingDirectory) + files(cameraDirectory)).filter { now - it.lastModified() > TEMPORARY_MAX_AGE_MILLIS }
        val deleted = (orphans + stale).count { it.delete() }
        // Thumbnails of PDFs that are gone.
        files(PdfThumbnails.directory(context.cacheDir))
            .filterNot { File(directory, it.name.removeSuffix(PdfThumbnails.SUFFIX)).exists() }
            .forEach { it.delete() }
        deleted
    }

    /**
     * After an import (SPEC §11, step 5): the attachments folder becomes the backup's files named
     * in [names], and cached PDF pages go, since the same names may now be other files.
     */
    suspend fun replaceAll(source: File, names: Set<String>) = io {
        directory.mkdirs()
        files(directory).forEach { it.delete() }
        files(PdfThumbnails.directory(context.cacheDir)).forEach { it.delete() }
        files(source).filter { it.name in names && isPlain(it.name) }.forEach { move(it, file(it.name)) }
    }

    private fun files(dir: File): List<File> = dir.listFiles()?.filter { it.isFile }.orEmpty()

    /** Same folder tree, so a rename is enough; a copy is the fallback. */
    private fun move(from: File, to: File): Boolean {
        if (!from.exists()) return false
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return true
    }

    private suspend fun io(block: () -> Unit) = withContext(Dispatchers.IO) { block() }

    companion object {
        const val DIRECTORY_NAME = "attachments"
        const val PENDING_DIRECTORY_NAME = "attachments-pending"
        const val CAMERA_DIRECTORY_NAME = "camera"

        /** Files saved this recently may still be getting their row. */
        const val ORPHAN_GRACE_MILLIS = 60L * 60 * 1000

        /** Pending and camera files older than this were abandoned. */
        const val TEMPORARY_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000

        fun authority(context: Context): String = "${context.packageName}.files"

        /** Internal names are plain file names: never follow a path. */
        fun isPlain(fileName: String): Boolean =
            fileName.isNotBlank() && fileName != "." && fileName != ".." && File(fileName).name == fileName

        private fun plain(fileName: String): String {
            require(isPlain(fileName)) { "Not a plain file name: $fileName" }
            return fileName
        }
    }
}
