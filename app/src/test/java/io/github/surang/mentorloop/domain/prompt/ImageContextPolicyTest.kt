package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageContextPolicyTest {
    @Test
    fun onlyMostRecentUserImageIdsAreIncluded() {
        val history = listOf(
            ChatMessage(id = 1, role = ChatRole.User, content = "图1", timestamp = 1, kind = MessageKind.Image, imageId = 101),
            ChatMessage(id = 2, role = ChatRole.Mentor, content = "回复1", timestamp = 2),
            ChatMessage(id = 3, role = ChatRole.User, content = "图2", timestamp = 3, kind = MessageKind.Image, imageId = 102),
            ChatMessage(id = 4, role = ChatRole.User, content = "图3", timestamp = 4, kind = MessageKind.Image, imageId = 103),
            ChatMessage(id = 5, role = ChatRole.User, content = "图4", timestamp = 5, kind = MessageKind.Image, imageId = 104),
            ChatMessage(id = 6, role = ChatRole.Mentor, content = "回复2", timestamp = 6, kind = MessageKind.Image, imageId = 999),
            ChatMessage(id = 7, role = ChatRole.User, content = "普通文本", timestamp = 7),
        )

        assertEquals(
            setOf(104L, 103L, 102L),
            ImageContextPolicy.recentImageIds(history),
        )
        assertEquals(
            setOf(104L, 103L),
            ImageContextPolicy.recentImageIds(history, maxImages = 2),
        )
        assertEquals(emptySet<Long>(), ImageContextPolicy.recentImageIds(history, maxImages = 0))
    }

    @Test
    fun recentImagesRespectTokenBudgetNewestFirst() {
        val history = listOf(
            ChatMessage(id = 1, role = ChatRole.User, content = "图1", timestamp = 1, kind = MessageKind.Image, imageId = 101),
            ChatMessage(id = 2, role = ChatRole.User, content = "图2", timestamp = 2, kind = MessageKind.Image, imageId = 102),
            ChatMessage(id = 3, role = ChatRole.User, content = "图3", timestamp = 3, kind = MessageKind.Image, imageId = 103),
            ChatMessage(id = 4, role = ChatRole.User, content = "图4", timestamp = 4, kind = MessageKind.Image, imageId = 104),
        )

        assertEquals(
            setOf(104L, 103L),
            ImageContextPolicy.recentImageIds(
                history = history,
                maxImageTokens = 1024,
                imageTokenCost = 512,
            ),
        )
        assertEquals(
            setOf(104L),
            ImageContextPolicy.recentImageIds(
                history = history,
                maxImageTokens = 512,
                imageTokenCost = 512,
            ),
        )
        assertEquals(
            emptySet<Long>(),
            ImageContextPolicy.recentImageIds(
                history = history,
                maxImageTokens = 511,
                imageTokenCost = 512,
            ),
        )
        assertEquals(
            setOf(104L),
            ImageContextPolicy.recentImageIds(
                history = history,
                maxImages = 1,
                maxImageTokens = 1024,
                imageTokenCost = 512,
            ),
        )
    }

    @Test
    fun omittedImageTextKeepsCaptionAndMarker() {
        assertEquals(
            "这是我的笔记\n【此前发送的图片已省略】",
            ImageContextPolicy.omittedImageText("  这是我的笔记  "),
        )
        assertEquals(
            ImageContextPolicy.OMITTED_IMAGE_MARKER,
            ImageContextPolicy.omittedImageText("   "),
        )
    }
}
