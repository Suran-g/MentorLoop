package io.github.surang.mentorloop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.domain.image.ImageInputError
import io.github.surang.mentorloop.platform.AndroidImageProcessor
import io.github.surang.mentorloop.platform.ImageProcessOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Random

@RunWith(AndroidJUnit4::class)
class AndroidImageProcessorTest {
    @Test
    fun compressesLargeImageTo1300LongEdgeJpeg() {
        val source = bitmapBytes(2600, 1000, Bitmap.CompressFormat.PNG)

        val outcome = AndroidImageProcessor().process(source, "image/png") as ImageProcessOutcome.Success

        assertEquals(1300, outcome.processed.width)
        assertEquals(500, outcome.processed.height)
        assertEquals("image/jpeg", outcome.processed.mimeType)
        assertTrue(outcome.processed.bytes.size >= 3)
        assertEquals(0xFF.toByte(), outcome.processed.bytes[0])
        assertEquals(0xD8.toByte(), outcome.processed.bytes[1])
        assertEquals(0xFF.toByte(), outcome.processed.bytes[2])
        val decoded = BitmapFactory.decodeByteArray(
            outcome.processed.bytes,
            0,
            outcome.processed.bytes.size,
        )
        assertEquals(1300, decoded.width)
        assertEquals(500, decoded.height)
    }

    @Test
    fun keepsSmallImageDimensionsAndReencodesAsJpeg() {
        val source = bitmapBytes(640, 480, Bitmap.CompressFormat.PNG)

        val outcome = AndroidImageProcessor().process(source, "image/png") as ImageProcessOutcome.Success

        assertEquals(640, outcome.processed.width)
        assertEquals(480, outcome.processed.height)
        assertEquals("image/jpeg", outcome.processed.mimeType)
        val decoded = BitmapFactory.decodeByteArray(
            outcome.processed.bytes,
            0,
            outcome.processed.bytes.size,
        )
        assertEquals(640, decoded.width)
        assertEquals(480, decoded.height)
    }

    @Test
    fun jpegQuality85ProducesSmallerOutputThanQuality100() {
        val noisy = noisyPngBytes(800, 600)
        val quality85 = AndroidImageProcessor(jpegQuality = 85)
            .process(noisy, "image/png") as ImageProcessOutcome.Success
        val quality100 = AndroidImageProcessor(jpegQuality = 100)
            .process(noisy, "image/png") as ImageProcessOutcome.Success

        assertEquals(800, quality85.processed.width)
        assertEquals(600, quality85.processed.height)
        assertEquals("image/jpeg", quality85.processed.mimeType)
        assertEquals(800, quality100.processed.width)
        assertTrue(
            "85% JPEG should be smaller than 100% JPEG",
            quality85.processed.bytes.size < quality100.processed.bytes.size,
        )
    }

    @Test
    fun appliesExifOrientationWhenCompressing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "exif-orientation-${System.nanoTime()}.jpg")
        try {
            val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(400 * 200)
            for (y in 0 until 200) {
                for (x in 0 until 400) {
                    pixels[y * 400 + x] = if (x < 200) Color.RED else Color.BLUE
                }
            }
            bitmap.setPixels(pixels, 0, 400, 0, 0, 400, 200)
            FileOutputStream(file).use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output)
            }
            bitmap.recycle()

            val exif = ExifInterface(file.absolutePath)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            exif.saveAttributes()

            val outcome = AndroidImageProcessor()
                .process(file.readBytes(), "image/jpeg") as ImageProcessOutcome.Success

            assertEquals(200, outcome.processed.width)
            assertEquals(400, outcome.processed.height)
            val decoded = BitmapFactory.decodeByteArray(
                outcome.processed.bytes,
                0,
                outcome.processed.bytes.size,
            )
            assertEquals(200, decoded.width)
            assertEquals(400, decoded.height)
            val top = decoded.getPixel(100, 100)
            val bottom = decoded.getPixel(100, 300)
            assertTrue("Top should be red after 90° rotation: $top", Color.red(top) > 150 && Color.blue(top) < 100)
            assertTrue("Bottom should be blue after 90° rotation: $bottom", Color.blue(bottom) > 150 && Color.red(bottom) < 100)
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsUnsupportedFormatAndCorruptBytes() {
        val png = bitmapBytes(64, 64, Bitmap.CompressFormat.PNG)
        val unsupported = AndroidImageProcessor().process(png, "image/bmp")
        assertEquals(
            ImageProcessOutcome.Rejected(ImageInputError.UnsupportedFormat),
            unsupported,
        )

        val bmpHeader = "BM".toByteArray() + ByteArray(64)
        assertEquals(
            ImageProcessOutcome.Rejected(ImageInputError.UnsupportedFormat),
            AndroidImageProcessor().process(bmpHeader, null),
        )

        assertEquals(
            ImageProcessOutcome.Rejected(ImageInputError.Unreadable),
            AndroidImageProcessor().process("not an image".toByteArray(), "image/jpeg"),
        )
    }

    @Test
    fun rejectsDimensionsOver8192Pixels() {
        val huge = bitmapBytes(8200, 8, Bitmap.CompressFormat.PNG)

        val outcome = AndroidImageProcessor().process(huge, "image/png")

        assertEquals(
            ImageProcessOutcome.Rejected(ImageInputError.DimensionsTooLarge),
            outcome,
        )
    }

    private fun bitmapBytes(
        width: Int,
        height: Int,
        format: Bitmap.CompressFormat,
    ): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(190, 80, 40))
        val output = ByteArrayOutputStream()
        bitmap.compress(format, 100, output)
        bitmap.recycle()
        return output.toByteArray()
    }

    private fun noisyPngBytes(width: Int, height: Int): ByteArray {
        val random = Random(42L)
        val pixels = IntArray(width * height) { random.nextInt() or 0xFF000000.toInt() }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        return output.toByteArray()
    }
}
