package io.github.surang.mentorloop.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import io.github.surang.mentorloop.domain.image.ImageInputError
import io.github.surang.mentorloop.domain.image.ImageValidation
import io.github.surang.mentorloop.domain.model.ProcessedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Validates a source image and re-encodes it as a JPEG with a bounded long edge. Runs on raw
 * bytes so it is independent of content providers and easy to verify in instrumented tests.
 */
class AndroidImageProcessor(
    private val jpegQuality: Int = ImageValidation.JPEG_QUALITY,
) {
    fun process(bytes: ByteArray, declaredMimeType: String?): ImageProcessOutcome {
        if (bytes.isEmpty()) return ImageProcessOutcome.Rejected(ImageInputError.Unreadable)

        ImageValidation.validateFileSize(bytes.size.toLong())?.let {
            return ImageProcessOutcome.Rejected(it)
        }
        ImageValidation.resolveSupportedMimeType(declaredMimeType, bytes)
            ?: return ImageProcessOutcome.Rejected(ImageInputError.UnsupportedFormat)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawWidth = bounds.outWidth
        val rawHeight = bounds.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) {
            return ImageProcessOutcome.Rejected(ImageInputError.Unreadable)
        }
        ImageValidation.validateDimensions(rawWidth, rawHeight)?.let {
            return ImageProcessOutcome.Rejected(it)
        }

        val orientation = readExifOrientation(bytes)
        val swapped = when (orientation) {
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSVERSE,
            ExifInterface.ORIENTATION_ROTATE_270,
            -> true
            else -> false
        }
        val orientedWidth = if (swapped) rawHeight else rawWidth
        val orientedHeight = if (swapped) rawWidth else rawHeight
        val (targetWidth, targetHeight) = ImageValidation.calculateTargetDimensions(
            orientedWidth,
            orientedHeight,
        )

        var sampleSize = 1
        val targetLongEdge = max(targetWidth, targetHeight)
        while (max(rawWidth, rawHeight) / (sampleSize * 2) >= targetLongEdge) {
            sampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return ImageProcessOutcome.Rejected(ImageInputError.Unreadable)

        return try {
            val oriented = applyExifOrientation(decoded, orientation)
            if (oriented !== decoded) decoded.recycle()
            val scaled = if (oriented.width == targetWidth && oriented.height == targetHeight) {
                oriented
            } else {
                Bitmap.createScaledBitmap(oriented, targetWidth, targetHeight, true).also {
                    if (it !== oriented) oriented.recycle()
                }
            }
            val output = ByteArrayOutputStream()
            val compressed = try {
                scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, output)
            } finally {
                scaled.recycle()
            }
            val processedBytes = output.toByteArray()
            if (!compressed || processedBytes.isEmpty()) {
                ImageProcessOutcome.Rejected(ImageInputError.Unreadable)
            } else {
                ImageProcessOutcome.Success(
                    ProcessedImage(
                        bytes = processedBytes,
                        mimeType = ImageValidation.OUTPUT_MIME_TYPE,
                        width = targetWidth,
                        height = targetHeight,
                    ),
                )
            }
        } catch (_: Exception) {
            ImageProcessOutcome.Rejected(ImageInputError.Unreadable)
        }
    }

    private fun readExifOrientation(bytes: ByteArray): Int = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true,
        )
    }
}
