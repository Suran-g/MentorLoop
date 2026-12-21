package io.github.surang.mentorloop.platform

import android.content.Context
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.domain.image.ImageInputError
import io.github.surang.mentorloop.domain.image.ImageValidation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Reads an image source with the provider limits enforced before decoding, compresses it, and
 * persists the compressed copy in app-private storage. Camera temp files created by our own
 * FileProvider are removed after the bytes have been copied.
 */
class AndroidImageImporter(
    private val context: Context,
    private val imageStore: ImageStore,
    private val nowMillis: () -> Long,
    private val processor: AndroidImageProcessor = AndroidImageProcessor(),
) : ImageImporter {
    override suspend fun import(source: ImageSource): ImageImportResult = withContext(Dispatchers.IO) {
        try {
            val loaded = when (source) {
                is ImageSource.RawBytes -> LoadedSource(
                    bytes = source.bytes,
                    declaredMimeType = source.declaredMimeType,
                )
                is ImageSource.ContentUri -> loadContentUri(source)
            }
            if (loaded.failure != null) {
                return@withContext ImageImportResult.Rejected(loaded.failure)
            }
            when (val outcome = processor.process(loaded.bytes!!, loaded.declaredMimeType)) {
                is ImageProcessOutcome.Rejected -> ImageImportResult.Rejected(outcome.error)
                is ImageProcessOutcome.Success -> {
                    try {
                        val attachment = imageStore.storeProcessed(outcome.processed, nowMillis())
                        ImageImportResult.Success(attachment)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        ImageImportResult.Rejected(ImageInputError.StorageFailed)
                    }
                }
            }
        } finally {
            if (source is ImageSource.ContentUri) {
                cleanupOwnFileProviderUri(source)
            }
        }
    }

    private fun loadContentUri(source: ImageSource.ContentUri): LoadedSource {
        val resolver = context.contentResolver
        val declaredMime = runCatching { resolver.getType(source.uri) }.getOrNull()
        val declaredLength = runCatching {
            resolver.openAssetFileDescriptor(source.uri, "r")?.use { it.length }
        }.getOrNull()
        if (declaredLength != null && declaredLength > ImageValidation.MAX_SOURCE_BYTES) {
            return LoadedSource(null, declaredMime, ImageInputError.TooLargeFile)
        }
        val bytes = try {
            resolver.openInputStream(source.uri)?.use { input -> readBounded(input) }
        } catch (tooLarge: SourceTooLargeException) {
            return LoadedSource(null, declaredMime, ImageInputError.TooLargeFile)
        } catch (_: Exception) {
            null
        } ?: return LoadedSource(null, declaredMime, ImageInputError.Unreadable)
        return LoadedSource(bytes, declaredMime)
    }

    private fun readBounded(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > ImageValidation.MAX_SOURCE_BYTES) throw SourceTooLargeException()
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun cleanupOwnFileProviderUri(source: ImageSource.ContentUri) {
        val ownAuthority = "${context.packageName}.fileprovider"
        if (source.uri.authority == ownAuthority) {
            runCatching { context.contentResolver.delete(source.uri, null, null) }
        }
    }

    private data class LoadedSource(
        val bytes: ByteArray?,
        val declaredMimeType: String?,
        val failure: ImageInputError? = null,
    )

    private class SourceTooLargeException : Exception()
}
