package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.ProcessedImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryImageStoreTest {
    @Test
    fun deletingMessageRemovesImageOnlyWhenNoOtherMessageReferencesIt() = runBlocking {
        val imageStore = InMemoryImageStore()
        val processed = ProcessedImage(
            bytes = byteArrayOf(1, 2, 3, 4),
            mimeType = "image/jpeg",
            width = 1300,
            height = 900,
        )
        val attachment = imageStore.storeProcessed(processed, createdAt = 123L)
        assertTrue(imageStore.exists(attachment.fileName))
        assertArrayEquals(processed.bytes, imageStore.readBytes(attachment.fileName))
        assertEquals(listOf(attachment), imageStore.attachments.first())

        val messageStore = InMemoryMessageStore(imageStore = imageStore)
        val first = messageStore.append(
            ChatMessage(
                role = ChatRole.User,
                content = "第一处引用",
                timestamp = 1L,
                kind = MessageKind.Image,
                imageId = attachment.id,
            ),
        )
        val second = messageStore.append(
            ChatMessage(
                role = ChatRole.User,
                content = "第二处引用",
                timestamp = 2L,
                kind = MessageKind.Image,
                imageId = attachment.id,
            ),
        )

        messageStore.delete(first.id)
        assertTrue(imageStore.exists(attachment.fileName))
        assertEquals(attachment, imageStore.getAttachment(attachment.id))
        assertEquals(listOf(second), messageStore.messages.first())

        messageStore.delete(second.id)
        assertFalse(imageStore.exists(attachment.fileName))
        assertNull(imageStore.getAttachment(attachment.id))
        assertTrue(imageStore.attachments.first().isEmpty())
        assertTrue(messageStore.messages.first().isEmpty())
    }

    @Test
    fun deletingPlainMessageKeepsUnrelatedImageAndDeleteAttachmentRemovesFile() = runBlocking {
        val imageStore = InMemoryImageStore()
        val attachment = imageStore.storeProcessed(
            ProcessedImage(byteArrayOf(9, 8, 7), "image/jpeg", 100, 100),
            createdAt = 10L,
        )
        val messageStore = InMemoryMessageStore(imageStore = imageStore)
        val text = messageStore.append(
            ChatMessage(role = ChatRole.User, content = "纯文本", timestamp = 1L),
        )
        messageStore.delete(text.id)
        assertTrue(imageStore.exists(attachment.fileName))

        imageStore.deleteAttachment(attachment.id)
        assertFalse(imageStore.exists(attachment.fileName))
        assertEquals(0, imageStore.attachmentCount())
    }
}
