package cl.francisco.bitacora.core.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Files and rows always agree (SPEC §10, "Archivos y base de datos siempre de acuerdo"). */
@RunWith(AndroidJUnit4::class)
class AttachmentStorageTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var now = 1_800_000_000_000L
    private lateinit var storage: AttachmentStorage

    @Before
    fun setUp() {
        storage = AttachmentStorage(context) { now }
    }

    @After
    fun tearDown() {
        listOf(storage.directory, storage.pendingDirectory, storage.cameraDirectory, PdfThumbnails.directory(context.cacheDir))
            .forEach { it.deleteRecursively() }
    }

    private fun File.write(ageMillis: Long = 0): File {
        parentFile?.mkdirs()
        writeText("contenido")
        setLastModified(now - ageMillis)
        return this
    }

    @Test
    fun `commit moves pending files in and rollback moves them back`() = runTest {
        storage.pendingFile("a.jpg").write()
        storage.pendingFile("b.pdf").write()

        storage.commit(listOf("a.jpg", "b.pdf"))
        assertTrue(storage.file("a.jpg").exists())
        assertFalse(storage.pendingFile("a.jpg").exists())
        assertEquals(now, storage.file("b.pdf").lastModified() / 1000 * 1000)

        storage.rollback(listOf("a.jpg", "b.pdf"))
        assertTrue(storage.pendingFile("a.jpg").exists())
        assertFalse(storage.file("b.pdf").exists())
    }

    @Test
    fun `deleting removes the file and its PDF thumbnail, never a path`() = runTest {
        val pdf = storage.file("doc.pdf").write()
        val thumbnail = PdfThumbnails.cacheFileFor(context.cacheDir, pdf).write()
        val outside = File(context.filesDir, "secreto.txt").write()

        storage.delete(listOf("doc.pdf", "../secreto.txt"))

        assertFalse(pdf.exists())
        assertFalse(thumbnail.exists())
        assertTrue(outside.exists())
        outside.delete()
    }

    @Test
    fun `discarding deletes pending files only`() = runTest {
        val pending = storage.pendingFile("a.jpg").write()
        val saved = storage.file("a.jpg").write()
        storage.discardPending(listOf("a.jpg"))
        assertFalse(pending.exists())
        assertTrue(saved.exists())
    }

    @Test
    fun `cleanup deletes orphans and day-old temporary files, keeping what may still be in use`() = runTest {
        val hour = 60L * 60 * 1000
        val referenced = storage.file("guardado.jpg").write(ageMillis = 48 * hour)
        val orphan = storage.file("huerfano.jpg").write(ageMillis = 2 * hour)
        // Just committed: its row may not be in the database yet.
        val justSaved = storage.file("recien.jpg").write(ageMillis = 10 * 60 * 1000)
        val oldPending = storage.pendingFile("viejo.jpg").write(ageMillis = 25 * hour)
        val draftPending = storage.pendingFile("borrador.jpg").write(ageMillis = 3 * hour)
        val oldCamera = File(storage.cameraDirectory, "camara.jpg").write(ageMillis = 25 * hour)
        val orphanThumbnail = PdfThumbnails.cacheFileFor(context.cacheDir, storage.file("borrado.pdf")).write()

        val deleted = storage.cleanUp(referenced = setOf("guardado.jpg"))

        assertEquals(3, deleted)
        assertTrue(referenced.exists())
        assertFalse(orphan.exists())
        assertTrue(justSaved.exists())
        assertFalse(oldPending.exists())
        assertTrue(draftPending.exists())
        assertFalse(oldCamera.exists())
        assertFalse(orphanThumbnail.exists())
    }

    @Test
    fun `camera files get a content URI from FileProvider`() {
        // FileProvider matches its roots with "/": under Windows the JVM paths never match.
        assumeFalse(File.separatorChar == '\\')
        val file = storage.newCameraFile()
        val uri = storage.uriFor(file)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.files", uri.authority)
        assertTrue(file.name.endsWith(".jpg"))
    }
}
