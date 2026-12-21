package io.github.surang.mentorloop.domain.image

import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure image input rules shared by the Android processor and JVM unit tests. DeepSeek vision
 * accepts JPEG, PNG, GIF, and WebP up to 32 MiB per source file and 8192 px per side; locally we
 * always re-encode to a JPEG whose long edge is at most 1300 px at 85% quality.
 */
object ImageValidation {
    const val MAX_SOURCE_BYTES: Long = 32L * 1024L * 1024L
    const val MAX_DIMENSION_PX: Int = 8192
    const val TARGET_LONG_EDGE_PX: Int = 1300
    const val JPEG_QUALITY: Int = 85
    const val OUTPUT_MIME_TYPE: String = "image/jpeg"

    val SUPPORTED_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/png",
        "image/gif",
        "image/webp",
    )

    fun normalizeMimeType(raw: String?): String? = raw
        ?.trim()
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase()
        ?.takeIf { it.isNotEmpty() }

    /** Best-effort sniffing from magic bytes; used when a provider returns no/octet-stream type. */
    fun detectMimeType(bytes: ByteArray): String? {
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return "image/jpeg"
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 6) {
            val header = String(bytes, 0, 6, Charsets.ISO_8859_1)
            if (header == "GIF87a" || header == "GIF89a") return "image/gif"
        }
        if (bytes.size >= 12 &&
            String(bytes, 0, 4, Charsets.ISO_8859_1) == "RIFF" &&
            String(bytes, 8, 4, Charsets.ISO_8859_1) == "WEBP"
        ) {
            return "image/webp"
        }
        return null
    }

    /**
     * Resolves the source MIME type. An explicit unsupported declared type is rejected; a missing
     * or generic type falls back to magic-byte sniffing. Returns null when unsupported.
     */
    fun resolveSupportedMimeType(declaredMimeType: String?, bytes: ByteArray): String? {
        val declared = normalizeMimeType(declaredMimeType)
        if (declared != null && declared in SUPPORTED_MIME_TYPES) return declared
        if (declared != null && declared != "application/octet-stream") return null
        return detectMimeType(bytes)
    }

    fun validateFileSize(byteCount: Long): ImageInputError? = when {
        byteCount <= 0L -> ImageInputError.Unreadable
        byteCount > MAX_SOURCE_BYTES -> ImageInputError.TooLargeFile
        else -> null
    }

    fun validateDimensions(width: Int, height: Int): ImageInputError? = when {
        width <= 0 || height <= 0 -> ImageInputError.Unreadable
        width > MAX_DIMENSION_PX || height > MAX_DIMENSION_PX -> ImageInputError.DimensionsTooLarge
        else -> null
    }

    fun calculateTargetDimensions(
        width: Int,
        height: Int,
        maxLongEdge: Int = TARGET_LONG_EDGE_PX,
    ): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        require(maxLongEdge > 0) { "Target long edge must be positive" }
        val longEdge = max(width, height)
        if (longEdge <= maxLongEdge) return width to height
        val scale = maxLongEdge.toDouble() / longEdge.toDouble()
        val scaledWidth = (width * scale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (height * scale).roundToInt().coerceAtLeast(1)
        return scaledWidth to scaledHeight
    }

    fun buildDataUrl(mimeType: String, bytes: ByteArray): String =
        "data:$mimeType;base64," + Base64.getEncoder().encodeToString(bytes)
}

enum class ImageInputError {
    UnsupportedFormat,
    TooLargeFile,
    DimensionsTooLarge,
    Unreadable,
    StorageFailed,
    PickFailed,
}
