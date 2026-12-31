package io.github.thanhkaiba.kaimem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import io.github.thanhkaiba.kaimem.data.Images
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

/** Every page reading starts here, so a photo must come out readable and no larger than needed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ImagesTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun photo(name: String, width: Int, height: Int): Uri {
        val file = File(context.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun size(jpeg: ByteArray): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        return bounds.outWidth to bounds.outHeight
    }

    @Test
    fun `a large photo is shrunk to the long edge and written to the page file`() {
        val target = Images.pageFile(context, "big")
        val jpeg = Images.prepare(context, photo("big.jpg", 5000, 3000), target)
        assertEquals(2400 to 1440, size(jpeg))
        assertEquals(jpeg.size.toLong(), target.length())
    }

    @Test
    fun `a small photo keeps its size`() {
        val jpeg = Images.prepare(context, photo("small.jpg", 800, 600), Images.pageFile(context, "small"))
        assertEquals(800 to 600, size(jpeg))
    }

    @Test
    fun `a file that is not a picture is refused`() {
        val text = File(context.cacheDir, "note.txt").apply { writeText("not a picture") }
        assertThrows(IOException::class.java) { Images.prepare(context, Uri.fromFile(text), Images.pageFile(context, "text")) }
        assertThrows(IOException::class.java) {
            Images.prepare(context, Uri.fromFile(File(context.cacheDir, "missing.jpg")), Images.pageFile(context, "missing"))
        }
    }

    @Test
    fun `only old leftovers are cleared`() {
        val old = Images.pageFile(context, "old").apply { parentFile?.mkdirs(); writeText("x") }
        val recent = Images.pageFile(context, "recent").apply { writeText("x") }
        val now = System.currentTimeMillis()
        old.setLastModified(now - 2 * 60 * 60 * 1000)
        Images.clearLeftovers(context, now)
        assertFalse(old.exists())
        assertTrue(recent.exists())
    }
}
