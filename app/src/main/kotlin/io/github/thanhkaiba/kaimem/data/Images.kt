package io.github.thanhkaiba.kaimem.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** Gets a photo of a notebook page ready to be read and stored. */
object Images {
    /**
     * The longest side kept, in pixels. Handwriting needs detail, and this is close to the most
     * the model looks at; a larger photo would cost upload time and storage for nothing.
     */
    private const val LONG_EDGE = 2400
    private const val JPEG_QUALITY = 85

    /**
     * Reads the photo at [source], turns it upright, shrinks it to [LONG_EDGE] and writes it to
     * [target] as a JPEG. Returns the bytes written.
     */
    fun prepare(context: Context, source: Uri, target: File): ByteArray {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // A bounds-only decode returns null by design, so only the stream is checked here.
        (resolver.openInputStream(source) ?: throw IOException("Cannot open $source"))
            .use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) throw IOException("Not an image: $source")

        // Decode at the smallest power-of-two reduction that still leaves at least LONG_EDGE.
        var sample = 1
        while (longest / (sample * 2) >= LONG_EDGE) sample *= 2
        val decoded = resolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("Cannot decode $source")

        val orientation = resolver.openInputStream(source)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        val decodedLongest = maxOf(decoded.width, decoded.height)
        if (decodedLongest > LONG_EDGE) {
            val scale = LONG_EDGE.toFloat() / decodedLongest
            matrix.postScale(scale, scale)
        }
        val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (upright !== decoded) decoded.recycle()

        val bytes = ByteArrayOutputStream().use { out ->
            upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
        upright.recycle()
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return bytes
    }

    /** Where a page being read is kept until the person has saved or dropped the reading. */
    fun pageFile(context: Context, pageId: String) = File(pagesDir(context), "$pageId.jpg")

    private fun pagesDir(context: Context) = File(context.filesDir, "pages")

    /**
     * Removes page photos left behind by a reading that never finished (the app was closed in
     * the middle). Recent files are left alone: one of them may be a reading still under way.
     */
    fun clearLeftovers(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        pagesDir(context).listFiles()?.forEach { if (nowMillis - it.lastModified() > LEFTOVER_MILLIS) it.delete() }
    }

    private const val LEFTOVER_MILLIS = 60 * 60 * 1000L

    /** Where the camera app is asked to save a new photo. */
    fun captureFile(context: Context) = File(File(context.cacheDir, "capture"), "capture.jpg")
}
