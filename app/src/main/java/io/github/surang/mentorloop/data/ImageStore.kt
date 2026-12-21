package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.domain.model.ProcessedImage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Metadata + app-private file storage for compressed chat images. Production uses Room plus a
 * directory under `filesDir/images`; tests use [InMemoryImageStore] through the container seam.
 */
interface ImageStore {
    val attachments: Flow<List<ImageAttachment>>

    suspend fun storeProcessed(processed: ProcessedImage, createdAt: Long): ImageAttachment

    suspend fun getAttachment(id: Long): ImageAttachment?

    /** Removes the metadata row and the local file. Callers decide whether references remain. */
    suspend fun deleteAttachment(id: Long)

    suspend fun readBytes(fileName: String): ByteArray?

    fun exists(fileName: String): Boolean

    /** Removes every attachment row and every app-private image file, including orphans. */
    suspend fun clearAll()
}

class InMemoryImageStore : ImageStore {
    private val state = MutableStateFlow<List<ImageAttachment>>(emptyList())
    private val files = mutableMapOf<String, ByteArray>()
    private var nextId: Long = 1L

    override val attachments: Flow<List<ImageAttachment>> = state

    override suspend fun storeProcessed(
        processed: ProcessedImage,
        createdAt: Long,
    ): ImageAttachment {
        val id = nextId++
        val fileName = "img_$id.jpg"
        val attachment = ImageAttachment(
            id = id,
            fileName = fileName,
            mimeType = processed.mimeType,
            width = processed.width,
            height = processed.height,
            sizeBytes = processed.bytes.size.toLong(),
            createdAt = createdAt,
        )
        files[fileName] = processed.bytes.copyOf()
        state.value = state.value + attachment
        return attachment
    }

    override suspend fun getAttachment(id: Long): ImageAttachment? =
        state.value.firstOrNull { it.id == id }

    override suspend fun deleteAttachment(id: Long) {
        val attachment = state.value.firstOrNull { it.id == id } ?: return
        state.value = state.value.filterNot { it.id == id }
        files.remove(attachment.fileName)
    }

    override suspend fun readBytes(fileName: String): ByteArray? = files[fileName]?.copyOf()

    override fun exists(fileName: String): Boolean = files.containsKey(fileName)

    override suspend fun clearAll() {
        state.value = emptyList()
        files.clear()
        nextId = 1L
    }

    fun attachmentCount(): Int = state.value.size

    fun fileNames(): List<String> = files.keys.sorted()
}

/** Small helper used by stores that only need to know whether a filename is still referenced. */
internal fun List<ImageAttachment>.fileNameOf(imageId: Long): String? =
    firstOrNull { it.id == imageId }?.fileName

internal fun newImageFileName(): String = "img_${UUID.randomUUID()}.jpg"
