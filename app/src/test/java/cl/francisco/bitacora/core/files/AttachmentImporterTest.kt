package cl.francisco.bitacora.core.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.testutil.FakeTimeProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.RandomAccessFile

/** Processing on attach (SPEC §10, "Al adjuntar"), with real pixels. Today is 19-11-2026. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachmentImporterTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var storage: AttachmentStorage
    private lateinit var importer: AttachmentImporter
    private lateinit var source: File

    @Before
    fun setUp() {
        storage = AttachmentStorage(context)
        importer = AttachmentImporter(context, storage, FakeTimeProvider())
        source = File(context.cacheDir, "fuente").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        listOf(storage.pendingDirectory, storage.cameraDirectory, source).forEach { it.deleteRecursively() }
    }

    private fun bitmapFile(name: String, width: Int, height: Int, format: Bitmap.CompressFormat, color: Int = Color.RED): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return File(source, name).also { file -> file.outputStream().use { bitmap.compress(format, 90, it) } }
    }

    private fun bounds(file: File): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        return options.outWidth to options.outHeight
    }

    private fun imported(result: ImportResult) = (result as ImportResult.Imported).attachment

    @Test
    fun `large photos shrink to 2560 px on the longest side and become JPEG`() = runTest {
        val photo = bitmapFile("Paisaje.png", 4000, 3000, Bitmap.CompressFormat.PNG)

        val attachment = imported(importer.importImage(Uri.fromFile(photo)))

        assertEquals("Paisaje.png", attachment.displayName)
        assertEquals(Attachment.MIME_JPEG, attachment.mimeType)
        assertTrue(attachment.fileName.endsWith(".jpg"))
        val stored = storage.pendingFile(attachment.fileName)
        assertEquals(2560 to 1920, bounds(stored))
        assertEquals(stored.length(), attachment.sizeBytes)
        assertEquals("image/jpeg", BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(stored.path, it) }.outMimeType)
    }

    @Test
    fun `the EXIF orientation is applied and no metadata survives, GPS included`() = runTest {
        val photo = bitmapFile("Boleta.jpg", 400, 200, Bitmap.CompressFormat.JPEG)
        ExifInterface(photo.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setLatLong(-33.45, -70.66)
            saveAttributes()
        }

        val stored = storage.pendingFile(imported(importer.importImage(Uri.fromFile(photo))).fileName)

        assertEquals(200 to 400, bounds(stored))
        val exif = ExifInterface(stored.path)
        assertNull(exif.latLong)
        assertEquals(ExifInterface.ORIENTATION_UNDEFINED, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED))
    }

    @Test
    fun `transparent pixels turn white`() = runTest {
        val logo = bitmapFile("Logo.png", 20, 20, Bitmap.CompressFormat.PNG, color = Color.TRANSPARENT)
        val stored = storage.pendingFile(imported(importer.importImage(Uri.fromFile(logo))).fileName)
        val pixel = BitmapFactory.decodeFile(stored.path).getPixel(10, 10)
        assertTrue(Color.red(pixel) > 240 && Color.green(pixel) > 240 && Color.blue(pixel) > 240)
    }

    @Test
    fun `a camera photo is named by the date and its temporary file goes`() = runTest {
        val shot = bitmapFile("toma.jpg", 300, 200, Bitmap.CompressFormat.JPEG)
        val target = storage.newCameraFile()
        shot.copyTo(target)

        val attachment = imported(importer.importCameraPhoto(target))

        assertEquals("Foto del 19-11-2026.jpg", attachment.displayName)
        assertFalse(target.exists())
        assertTrue(storage.pendingFile(attachment.fileName).exists())
    }

    @Test
    fun `something that is not an image is rejected`() = runTest {
        val text = File(source, "notas.txt").apply { writeText("no es una foto") }
        assertEquals(ImportResult.Unreadable("notas.txt"), importer.importImage(Uri.fromFile(text)))
        assertEquals(emptyList<String>(), storage.pendingDirectory.list()?.toList().orEmpty())
    }

    @Test
    fun `PDFs are copied as they are, up to 20 MB`() = runTest {
        val content = "%PDF-1.4\n% examen\n".toByteArray()
        val pdf = File(source, "Examen.pdf").apply { writeBytes(content) }

        val attachment = imported(importer.importPdf(Uri.fromFile(pdf)))

        assertEquals("Examen.pdf", attachment.displayName)
        assertEquals(Attachment.MIME_PDF, attachment.mimeType)
        assertEquals(content.size.toLong(), attachment.sizeBytes)
        assertTrue(storage.pendingFile(attachment.fileName).readBytes().contentEquals(content))

        val fake = File(source, "Falso.pdf").apply { writeText("<html></html>") }
        assertEquals(ImportResult.Unreadable("Falso.pdf"), importer.importPdf(Uri.fromFile(fake)))

        val big = File(source, "Escaneo.pdf")
        RandomAccessFile(big, "rw").use { it.setLength(Attachment.MAX_SIZE_BYTES + 1) }
        assertEquals(ImportResult.TooLarge("Escaneo.pdf"), importer.importPdf(Uri.fromFile(big)))
        assertEquals(1, storage.pendingDirectory.list()?.size)
    }

    @Test
    fun `the sample size keeps at least 2560 px before the final scaling`() {
        assertEquals(1, ImageCompressor.sampleSize(4000, 3000))
        assertEquals(2, ImageCompressor.sampleSize(6000, 4000))
        assertEquals(4, ImageCompressor.sampleSize(12000, 9000))
        assertEquals(1, ImageCompressor.sampleSize(800, 600))
    }
}
