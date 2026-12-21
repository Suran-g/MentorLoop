package io.github.surang.mentorloop.platform

import android.net.Uri
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.domain.image.ImageInputError
import kotlinx.coroutines.flow.Flow

/** Raw input handed to [ImageImporter]. Camera/gallery use content URIs; tests may use bytes. */
sealed interface ImageSource {
    data class ContentUri(val uri: Uri) : ImageSource

    data class RawBytes(
        val bytes: ByteArray,
        val declaredMimeType: String? = null,
    ) : ImageSource {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RawBytes) return false
            return bytes.contentEquals(other.bytes) && declaredMimeType == other.declaredMimeType
        }

        override fun hashCode(): Int =
            31 * bytes.contentHashCode() + (declaredMimeType?.hashCode() ?: 0)
    }
}

sealed interface ImagePickResult {
    data class Success(val source: ImageSource) : ImagePickResult

    data object Cancelled : ImagePickResult

    data class Failure(val error: ImageInputError = ImageInputError.PickFailed) : ImagePickResult
}

sealed interface ImageImportResult {
    data class Success(val attachment: ImageAttachment) : ImageImportResult

    data class Rejected(val error: ImageInputError) : ImageImportResult
}

sealed interface ImageProcessOutcome {
    data class Success(val processed: io.github.surang.mentorloop.domain.model.ProcessedImage) :
        ImageProcessOutcome

    data class Rejected(val error: ImageInputError) : ImageProcessOutcome
}

/**
 * Platform boundary for picking from the system photo picker or camera. Production registers
 * activity-result launchers; seam tests supply a fake that returns deterministic sources.
 */
interface ImagePicker {
    val results: Flow<ImagePickResult>

    fun pickFromGallery()

    fun captureWithCamera()
}

interface ImageImporter {
    suspend fun import(source: ImageSource): ImageImportResult
}
