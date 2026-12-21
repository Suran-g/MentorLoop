package io.github.surang.mentorloop.domain.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ImageValidationTest {
    @Test
    fun supportedMimeTypesAreAcceptedIncludingParametersAndCase() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        ImageValidation.SUPPORTED_MIME_TYPES.forEach { mime ->
            assertEquals(
                mime,
                ImageValidation.resolveSupportedMimeType(mime, pngBytes),
            )
        }
        assertEquals(
            "image/jpeg",
            ImageValidation.resolveSupportedMimeType("IMAGE/JPEG; charset=binary", pngBytes),
        )
        assertEquals(
            "image/webp",
            ImageValidation.resolveSupportedMimeType(null, webpHeader()),
        )
        assertEquals(
            "image/gif",
            ImageValidation.resolveSupportedMimeType("application/octet-stream", "GIF89a".toByteArray()),
        )
    }

    @Test
    fun unsupportedMimeTypesAreRejected() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertNull(ImageValidation.resolveSupportedMimeType("image/bmp", pngBytes))
        assertNull(ImageValidation.resolveSupportedMimeType("image/heic", pngBytes))
        assertNull(ImageValidation.resolveSupportedMimeType("image/svg+xml", pngBytes))
        assertNull(ImageValidation.resolveSupportedMimeType(null, "BM".toByteArray() + ByteArray(20)))
        assertNull(ImageValidation.resolveSupportedMimeType(null, ByteArray(0)))
    }

    @Test
    fun detectsSupportedFormatsByMagicBytes() {
        assertEquals("image/jpeg", ImageValidation.detectMimeType(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("image/png", ImageValidation.detectMimeType(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals("image/gif", ImageValidation.detectMimeType("GIF87a".toByteArray()))
        assertEquals("image/webp", ImageValidation.detectMimeType(webpHeader()))
        assertNull(ImageValidation.detectMimeType("not-an-image".toByteArray()))
    }

    @Test
    fun rejectsEmptyAndOversizedFiles() {
        assertEquals(ImageInputError.Unreadable, ImageValidation.validateFileSize(0L))
        assertNull(ImageValidation.validateFileSize(ImageValidation.MAX_SOURCE_BYTES))
        assertEquals(
            ImageInputError.TooLargeFile,
            ImageValidation.validateFileSize(ImageValidation.MAX_SOURCE_BYTES + 1),
        )
        assertEquals(32L * 1024L * 1024L, ImageValidation.MAX_SOURCE_BYTES)
    }

    @Test
    fun rejectsInvalidAndOversizedDimensions() {
        assertNull(ImageValidation.validateDimensions(8192, 8192))
        assertEquals(
            ImageInputError.DimensionsTooLarge,
            ImageValidation.validateDimensions(8193, 100),
        )
        assertEquals(
            ImageInputError.DimensionsTooLarge,
            ImageValidation.validateDimensions(100, 8193),
        )
        assertEquals(ImageInputError.Unreadable, ImageValidation.validateDimensions(0, 100))
        assertEquals(ImageInputError.Unreadable, ImageValidation.validateDimensions(-1, 100))
        assertEquals(8192, ImageValidation.MAX_DIMENSION_PX)
    }

    @Test
    fun calculatesTargetDimensionsForLongEdge1300() {
        assertEquals(1300 to 500, ImageValidation.calculateTargetDimensions(2600, 1000))
        assertEquals(500 to 1300, ImageValidation.calculateTargetDimensions(1000, 2600))
        assertEquals(640 to 480, ImageValidation.calculateTargetDimensions(640, 480))
        assertEquals(1300 to 1300, ImageValidation.calculateTargetDimensions(2600, 2600))
        assertEquals(1300 to 650, ImageValidation.calculateTargetDimensions(2601, 1301))
        assertEquals(1300 to 1, ImageValidation.calculateTargetDimensions(10000, 3))
        assertEquals(1300, ImageValidation.TARGET_LONG_EDGE_PX)
        assertEquals(85, ImageValidation.JPEG_QUALITY)
    }

    @Test
    fun buildsBase64JpegDataUrl() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val dataUrl = ImageValidation.buildDataUrl("image/jpeg", bytes)
        assertTrue(dataUrl.startsWith("data:image/jpeg;base64,"))
        val encoded = dataUrl.substringAfter("base64,")
        assertArrayEquals(bytes, Base64.getDecoder().decode(encoded))
    }

    private fun webpHeader(): ByteArray =
        "RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray()
}
