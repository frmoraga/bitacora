package cl.francisco.bitacora.core.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Photos as the app keeps them (SPEC §10): turned as the EXIF orientation says, at most 2.560 px
 * per side and saved as JPEG of quality 85. Re-encoding drops every EXIF tag, GPS position included.
 */
object ImageCompressor {
    const val MAX_SIDE = 2560
    const val JPEG_QUALITY = 85

    /**
     * Reads the image three times through [open] (size, orientation, pixels) and writes [target].
     * False when it is not an image Android can decode (HEIC needs Android 9).
     */
    fun compress(open: () -> InputStream?, target: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // With inJustDecodeBounds the result is always null: only the options tell the size.
        (open() ?: return false).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

        val orientation = open()?.use { stream ->
            runCatching { ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        val decoded = open()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return false
        val result = flatten(orient(fit(decoded), orientation))

        target.parentFile?.mkdirs()
        val written = target.outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        result.recycle()
        return written
    }

    /** The largest power of two that still leaves the longest side at 2.560 px or more. */
    fun sampleSize(width: Int, height: Int): Int {
        val longest = max(width, height)
        var sample = 1
        while (longest / (sample * 2) >= MAX_SIDE) sample *= 2
        return sample
    }

    private fun fit(bitmap: Bitmap): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= MAX_SIDE) return bitmap
        val ratio = MAX_SIDE.toFloat() / longest
        val width = (bitmap.width * ratio).roundToInt().coerceIn(1, MAX_SIDE)
        val height = (bitmap.height * ratio).roundToInt().coerceIn(1, MAX_SIDE)
        return bitmap.scale(width, height, filter = true).also { if (it !== bitmap) bitmap.recycle() }
    }

    private fun orient(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            .also { if (it !== bitmap) bitmap.recycle() }
    }

    /** JPEG has no transparency: transparent pixels go white instead of black. */
    private fun flatten(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val opaque = createBitmap(bitmap.width, bitmap.height)
        Canvas(opaque).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        bitmap.recycle()
        return opaque
    }
}
