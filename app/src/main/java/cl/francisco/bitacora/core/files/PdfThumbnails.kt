package cl.francisco.bitacora.core.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import java.io.File
import kotlin.math.roundToInt

/** First page of a PDF as a PNG in `cacheDir`, rendered once and reused (SPEC §10). */
object PdfThumbnails {
    const val SUFFIX = ".png"
    private const val DIRECTORY_NAME = "pdf-thumbnails"
    private const val WIDTH_PX = 360

    fun directory(cacheDir: File): File = File(cacheDir, DIRECTORY_NAME)

    /** `pdf-thumbnails/UUID.pdf.png`, so the PDF it belongs to is known from the name. */
    fun cacheFileFor(cacheDir: File, pdf: File): File = File(directory(cacheDir), pdf.name + SUFFIX)

    /** Renders on the calling thread: call it from a background dispatcher. Null when unreadable. */
    fun firstPage(cacheDir: File, pdf: File): File? {
        val cached = cacheFileFor(cacheDir, pdf)
        if (cached.length() > 0) return cached
        if (!pdf.exists()) return null
        return runCatching {
            ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    if (renderer.pageCount == 0) return null
                    renderer.openPage(0).use { page ->
                        val height = (WIDTH_PX * page.height.toFloat() / page.width).roundToInt().coerceAtLeast(1)
                        val bitmap = createBitmap(WIDTH_PX, height)
                        // PDFs assume a white page.
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        cached.parentFile?.mkdirs()
                        cached.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        bitmap.recycle()
                        cached
                    }
                }
            }
        }.getOrNull()
    }
}
