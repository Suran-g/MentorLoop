package io.github.surang.mentorloop.domain.model

/**
 * Metadata for one compressed image stored in app-private storage. The binary lives in a file
 * named [fileName] inside the image store's private directory; messages reference this record by
 * [id] so a local file can be removed only when no message references it anymore.
 */
data class ImageAttachment(
    val id: Long = 0L,
    val fileName: String,
    val mimeType: String = "image/jpeg",
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val createdAt: Long,
)

/** A validated and compressed image ready to be written to app-private storage. */
data class ProcessedImage(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ProcessedImage) return false
        return bytes.contentEquals(other.bytes) &&
            mimeType == other.mimeType &&
            width == other.width &&
            height == other.height
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        return result
    }
}
