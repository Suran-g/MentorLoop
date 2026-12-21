package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.domain.model.ProcessedImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@Entity(tableName = "image_attachments")
data class ImageAttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileName: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val createdAt: Long,
)

@Dao
interface ImageAttachmentDao {
    @Query("SELECT * FROM image_attachments ORDER BY id ASC")
    fun observeAll(): Flow<List<ImageAttachmentEntity>>

    @Query("SELECT * FROM image_attachments WHERE id = :id")
    suspend fun loadById(id: Long): ImageAttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ImageAttachmentEntity): Long

    @Query("DELETE FROM image_attachments WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM image_attachments")
    suspend fun deleteAll()
}

class RoomImageStore(
    database: MentorLoopDatabase,
    private val imagesDir: File,
) : ImageStore {
    constructor(
        database: MentorLoopDatabase,
        context: Context,
    ) : this(database, File(context.applicationContext.filesDir, IMAGES_DIR_NAME))

    private val dao = database.imageAttachmentDao()

    override val attachments: Flow<List<ImageAttachment>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun storeProcessed(
        processed: ProcessedImage,
        createdAt: Long,
    ): ImageAttachment = withContext(Dispatchers.IO) {
        if (!imagesDir.exists() && !imagesDir.mkdirs()) {
            throw IOException("Unable to create image storage directory")
        }
        val fileName = newImageFileName()
        val target = File(imagesDir, fileName)
        val temp = File(imagesDir, "$fileName.tmp")
        try {
            temp.writeBytes(processed.bytes)
            if (!temp.renameTo(target)) {
                // Rename can fail on some file systems; fall back to a direct write.
                temp.delete()
                target.writeBytes(processed.bytes)
            }
            val id = dao.insert(
                ImageAttachmentEntity(
                    fileName = fileName,
                    mimeType = processed.mimeType,
                    width = processed.width,
                    height = processed.height,
                    sizeBytes = processed.bytes.size.toLong(),
                    createdAt = createdAt,
                ),
            )
            return@withContext ImageAttachment(
                id = id,
                fileName = fileName,
                mimeType = processed.mimeType,
                width = processed.width,
                height = processed.height,
                sizeBytes = processed.bytes.size.toLong(),
                createdAt = createdAt,
            )
        } catch (error: Exception) {
            temp.delete()
            target.delete()
            throw error
        }
    }

    override suspend fun getAttachment(id: Long): ImageAttachment? =
        dao.loadById(id)?.toDomain()

    override suspend fun deleteAttachment(id: Long) {
        val entity = dao.loadById(id) ?: return
        dao.deleteById(id)
        withContext(Dispatchers.IO) {
            File(imagesDir, entity.fileName).delete()
        }
    }

    override suspend fun readBytes(fileName: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = File(imagesDir, fileName)
        if (!file.isFile) null else runCatching { file.readBytes() }.getOrNull()
    }

    override fun exists(fileName: String): Boolean = File(imagesDir, fileName).isFile

    override suspend fun clearAll() {
        dao.deleteAll()
        withContext(Dispatchers.IO) {
            imagesDir.listFiles()?.forEach { file -> file.deleteRecursively() }
        }
    }

    companion object {
        const val IMAGES_DIR_NAME = "images"
    }
}

private fun ImageAttachmentEntity.toDomain(): ImageAttachment = ImageAttachment(
    id = id,
    fileName = fileName,
    mimeType = mimeType,
    width = width,
    height = height,
    sizeBytes = sizeBytes,
    createdAt = createdAt,
)
