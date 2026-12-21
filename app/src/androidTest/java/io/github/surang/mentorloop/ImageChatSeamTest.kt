package io.github.surang.mentorloop

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.OpenAiCompatibleGateway
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryImageStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.platform.ImagePickResult
import io.github.surang.mentorloop.platform.ImageSource
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ImageChatSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var container: TestAppContainer? = null

    @After
    fun tearDown() {
        runCatching { container?.shutdown() }
    }

    private class SharedStores {
        val settings = InMemoryProviderSettingsStore()
        val profile = InMemoryMentorProfileStore(
            MentorPresets.gentleSenior().copy(name = "小导"),
        )
        val images = InMemoryImageStore()
        val messages = InMemoryMessageStore(imageStore = images)
        val keys = InMemoryApiKeyStore(TEST_KEY)
    }

    private fun newContainer(shared: SharedStores): TestAppContainer =
        TestAppContainer(
            settingsStore = shared.settings,
            profileStore = shared.profile,
            messageStore = shared.messages,
            imageStore = shared.images,
            apiKeyStore = shared.keys,
            httpClient = OpenAiCompatibleGateway.defaultHttpClient(),
        ).also { container = it }

    private fun configureMockProvider(testContainer: TestAppContainer) {
        runBlocking {
            testContainer.providerSettingsStore.save(
                ProviderSettings(
                    preset = ProviderPreset.DeepSeek,
                    baseUrl = testContainer.server.url("/").toString().trimEnd('/'),
                    model = "deepseek-flash",
                ),
            )
            testContainer.apiKeyStore.save(TEST_KEY)
        }
    }

    private fun openChatAndWaitEmpty() {
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_EMPTY_STATE)
    }

    private fun sseResponse(vararg chunks: String): MockResponse {
        val body = buildString {
            chunks.forEach { content ->
                append("data: {\"choices\":[{\"delta\":{\"content\":")
                append(MiniJson.quote(content))
                append("}}]}\n\n")
            }
            append("data: [DONE]\n\n")
        }
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "text/event-stream")
            .setBody(body)
    }

    private fun waitForText(text: String, substring: Boolean = true, timeoutMillis: Long = 8_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
        }
    }

    private fun waitForTag(tag: String, timeoutMillis: Long = 8_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun waitForNoTag(tag: String, timeoutMillis: Long = 8_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                false
            }.getOrDefault(true)
        }
    }

    private fun waitForMessages(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 8_000,
        predicate: (List<ChatMessage>) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.messageStore.messages.first()) }
            }.getOrDefault(false)
        }
    }

    private fun scrollToTag(tag: String) {
        runCatching {
            composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST)
                .performScrollToNode(hasTestTag(tag))
        }
    }

    private fun attachFromGallery(
        testContainer: TestAppContainer,
        bytes: ByteArray,
        mimeType: String,
    ) {
        testContainer.imagePicker.nextGalleryResult =
            ImagePickResult.Success(ImageSource.RawBytes(bytes, mimeType))
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ATTACH).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_PICK_GALLERY)
            .assertIsDisplayed()
            .performClick()
    }

    private fun attachFromCamera(
        testContainer: TestAppContainer,
        bytes: ByteArray,
        mimeType: String,
    ) {
        testContainer.imagePicker.nextCameraResult =
            ImagePickResult.Success(ImageSource.RawBytes(bytes, mimeType))
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ATTACH).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_PICK_CAMERA)
            .assertIsDisplayed()
            .performClick()
    }

    private fun waitForImagePreviewReady() {
        waitForTag(MentorLoopTestTags.CHAT_IMAGE_PREVIEW)
        waitForText("图片已就绪")
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_REMOVE).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun clickSend() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).assertIsEnabled().performClick()
    }

    @Test
    fun attachingImageWithCaptionSendsVisionPartsStreamsViewsFullscreenAndSurvivesRestart() {
        val shared = SharedStores()
        val first = newContainer(shared)
        configureMockProvider(first)
        first.server.enqueue(
            sseResponse("我看到了你的笔记，", "条件概率公式写得很清楚。"),
        )
        val sourceBytes = solidPngBytes(1600, 900)

        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }
        openChatAndWaitEmpty()
        attachFromGallery(first, sourceBytes, "image/png")
        waitForImagePreviewReady()
        waitForText("图片已就绪 · 1300 × 731")

        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT)
            .performTextReplacement("这是今天的学习笔记")
        clickSend()
        waitForMessages(first) { list ->
            list.size == 2 && list.last().status == MessageStatus.Sent
        }
        scrollToTag(MentorLoopTestTags.chatMessageTag(2))
        waitForText("我看到了你的笔记")
        waitForText("条件概率公式写得很清楚")

        val stored = runBlocking { first.messageStore.messages.first() }
        val userMessage = stored.first()
        val mentorMessage = stored.last()
        assertEquals(ChatRole.User, userMessage.role)
        assertEquals("这是今天的学习笔记", userMessage.content)
        assertEquals(MessageKind.Image, userMessage.kind)
        assertEquals(MessageStatus.Sent, userMessage.status)
        assertNotNull(userMessage.imageId)
        assertEquals("我看到了你的笔记，条件概率公式写得很清楚。", mentorMessage.content)

        val attachment = runBlocking { shared.images.getAttachment(userMessage.imageId!!) }
        assertNotNull(attachment)
        attachment!!
        assertEquals("image/jpeg", attachment.mimeType)
        assertEquals(1300, attachment.width)
        assertEquals(731, attachment.height)
        assertTrue(shared.images.exists(attachment.fileName))
        val compressedBytes = runBlocking { shared.images.readBytes(attachment.fileName) }
        assertNotNull(compressedBytes)
        compressedBytes!!
        assertEquals(attachment.sizeBytes, compressedBytes.size.toLong())
        assertEquals(0xFF.toByte(), compressedBytes[0])
        assertEquals(0xD8.toByte(), compressedBytes[1])

        val request = first.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(request)
        val payload = MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
        val sent = payload["messages"] as List<*>
        assertEquals(2, sent.size)
        val system = sent[0] as Map<*, *>
        assertEquals("system", system["role"])
        assertTrue((system["content"] as String).contains("小导"))
        val user = sent[1] as Map<*, *>
        assertEquals("user", user["role"])
        val parts = user["content"] as List<*>
        assertEquals(2, parts.size)
        val textPart = parts[0] as Map<*, *>
        assertEquals("text", textPart["type"])
        assertEquals("这是今天的学习笔记", textPart["text"])
        val imagePart = parts[1] as Map<*, *>
        assertEquals("image_url", imagePart["type"])
        val dataUrl = (imagePart["image_url"] as Map<*, *>)["url"] as String
        assertTrue(dataUrl.startsWith("data:image/jpeg;base64,"))
        val requestImageBytes = Base64.getDecoder().decode(dataUrl.substringAfter("base64,"))
        assertArrayEquals(compressedBytes, requestImageBytes)

        // Thumbnail renders and opens full-screen viewer.
        scrollToTag(MentorLoopTestTags.chatImageTag(userMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatImageTag(userMessage.id))
            .assertIsDisplayed()
            .performClick()
        waitForTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN_CLOSE).performClick()
        waitForNoTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN)

        // Recreate the container with shared persistent stores, simulating an app restart.
        val second = newContainer(shared)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        container = second
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("这是今天的学习笔记")
        waitForText("我看到了你的笔记")
        waitForTag(MentorLoopTestTags.chatMessageTag(userMessage.id))
        scrollToTag(MentorLoopTestTags.chatImageTag(userMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatImageTag(userMessage.id))
            .assertIsDisplayed()
            .performClick()
        waitForTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN_CLOSE).performClick()
        waitForNoTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN)
        assertEquals(attachment, runBlocking { second.imageStore.getAttachment(attachment.id) })
    }

    @Test
    fun imageOnlyMessageCanBeCapturedSentButBlankMessageCannotBeSent() {
        val shared = SharedStores()
        val testContainer = newContainer(shared)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(sseResponse("收到图片"))

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).assertIsNotEnabled()
        assertEquals(0, testContainer.server.requestCount)

        attachFromCamera(testContainer, solidPngBytes(1200, 900), "image/png")
        waitForImagePreviewReady()
        assertEquals(1, testContainer.imagePicker.cameraRequests)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).assertIsEnabled()
        clickSend()
        waitForText("收到图片")
        waitForMessages(testContainer) { list ->
            list.size == 2 && list.last().status == MessageStatus.Sent
        }

        val stored = runBlocking { testContainer.messageStore.messages.first() }
        val user = stored.first()
        assertEquals(ChatRole.User, user.role)
        assertEquals("", user.content)
        assertEquals(MessageKind.Image, user.kind)
        assertNotNull(user.imageId)
        val attachment = runBlocking { shared.images.getAttachment(user.imageId!!) }!!
        assertEquals(1200, attachment.width)
        assertEquals(900, attachment.height)

        val request = testContainer.server.takeRequest(3, TimeUnit.SECONDS)!!
        val payload = MiniJson.parse(request.body.readUtf8()) as Map<*, *>
        val sent = payload["messages"] as List<*>
        assertEquals(2, sent.size)
        val userPayload = sent[1] as Map<*, *>
        assertEquals("user", userPayload["role"])
        val parts = userPayload["content"] as List<*>
        assertEquals(1, parts.size)
        val imagePart = parts.single() as Map<*, *>
        assertEquals("image_url", imagePart["type"])
        assertTrue(
            ((imagePart["image_url"] as Map<*, *>)["url"] as String)
                .startsWith("data:image/jpeg;base64,"),
        )
    }

    @Test
    fun followUpRequestIncludesRecentImageContext() {
        val shared = SharedStores()
        val testContainer = newContainer(shared)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(sseResponse("第一轮回复"))
        testContainer.server.enqueue(sseResponse("第二轮回复"))

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        attachFromGallery(testContainer, solidPngBytes(1400, 800), "image/png")
        waitForImagePreviewReady()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT)
            .performTextReplacement("这是我的笔记")
        clickSend()
        waitForMessages(testContainer) { list -> list.size == 2 }
        scrollToTag(MentorLoopTestTags.chatMessageTag(2))
        waitForText("第一轮回复")
        assertNotNull(testContainer.server.takeRequest(3, TimeUnit.SECONDS))

        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT)
            .performTextReplacement("请帮我检查第二行公式")
        clickSend()
        waitForMessages(testContainer) { list -> list.size == 4 }
        scrollToTag(MentorLoopTestTags.chatMessageTag(4))
        waitForText("第二轮回复")

        val request = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(request)
        val payload = MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
        val messages = payload["messages"] as List<*>
        assertEquals(
            listOf("system", "user", "assistant", "user"),
            messages.map { (it as Map<*, *>)["role"] },
        )
        val earlierImageUser = messages[1] as Map<*, *>
        val imageParts = earlierImageUser["content"] as List<*>
        assertEquals(2, imageParts.size)
        assertEquals("text", (imageParts[0] as Map<*, *>)["type"])
        val imagePart = imageParts[1] as Map<*, *>
        assertEquals("image_url", imagePart["type"])
        assertTrue(
            ((imagePart["image_url"] as Map<*, *>)["url"] as String)
                .startsWith("data:image/jpeg;base64,"),
        )

        val assistant = messages[2] as Map<*, *>
        assertEquals("assistant", assistant["role"])
        assertEquals("第一轮回复", assistant["content"])
        assertFalse(assistant.containsKey("image_url"))

        val followUp = messages[3] as Map<*, *>
        assertEquals("user", followUp["role"])
        assertEquals("请帮我检查第二行公式", followUp["content"])
    }

    @Test
    fun unsupportedAndOversizedImagesShowClearErrorsAndSendNothing() {
        val shared = SharedStores()
        val testContainer = newContainer(shared)
        configureMockProvider(testContainer)

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()

        attachFromGallery(testContainer, solidPngBytes(64, 64), "image/bmp")
        waitForTag(MentorLoopTestTags.CHAT_IMAGE_ERROR)
        waitForText("不支持的图片格式")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_PREVIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).assertIsNotEnabled()
        assertTrue(runBlocking { testContainer.messageStore.messages.first() }.isEmpty())
        assertEquals(0, testContainer.server.requestCount)
        composeRule.onNodeWithText("知道了").performClick()
        waitForNoTag(MentorLoopTestTags.CHAT_IMAGE_ERROR)

        attachFromGallery(testContainer, solidPngBytes(8200, 8), "image/png")
        waitForTag(MentorLoopTestTags.CHAT_IMAGE_ERROR)
        waitForText("图片尺寸过大")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_PREVIEW).assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).assertIsNotEnabled()
        assertTrue(runBlocking { testContainer.messageStore.messages.first() }.isEmpty())
        assertEquals(0, testContainer.server.requestCount)
        assertEquals(0, shared.images.attachmentCount())
    }

    @Test
    fun removingStagedImageAndDeletingSentImageCleanUpLocalFiles() {
        val shared = SharedStores()
        val testContainer = newContainer(shared)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(sseResponse("收到"))

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()

        attachFromGallery(testContainer, solidPngBytes(900, 600), "image/png")
        waitForImagePreviewReady()
        val staged = runBlocking { shared.images.attachments.first() }.single()
        assertTrue(shared.images.exists(staged.fileName))
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_IMAGE_REMOVE).performClick()
        waitForNoTag(MentorLoopTestTags.CHAT_IMAGE_PREVIEW)
        composeRule.waitUntil(3_000) { !shared.images.exists(staged.fileName) }
        assertEquals(0, shared.images.attachmentCount())

        attachFromGallery(testContainer, solidPngBytes(900, 600), "image/png")
        waitForImagePreviewReady()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT).performTextReplacement("看图")
        clickSend()
        waitForMessages(testContainer) { list -> list.size == 2 && list.last().status == MessageStatus.Sent }
        scrollToTag(MentorLoopTestTags.chatMessageTag(2))
        waitForText("收到")

        val user = runBlocking { testContainer.messageStore.messages.first() }.first()
        val imageId = user.imageId!!
        val attachment = runBlocking { shared.images.getAttachment(imageId) }!!
        assertTrue(shared.images.exists(attachment.fileName))

        scrollToTag(MentorLoopTestTags.chatDeleteTag(user.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatDeleteTag(user.id)).performClick()
        composeRule.onNodeWithText("删除这条消息？").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_DELETE_DIALOG_CONFIRM).performClick()
        waitForMessages(testContainer) { list -> list.size == 1 && list.single().role == ChatRole.Mentor }
        composeRule.waitUntil(3_000) {
            runBlocking { shared.images.getAttachment(imageId) } == null &&
                !shared.images.exists(attachment.fileName)
        }
        assertEquals(0, shared.images.attachmentCount())
        composeRule.onNodeWithTag(MentorLoopTestTags.chatImageTag(user.id)).assertDoesNotExist()
    }

    private fun solidPngBytes(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(45, 120, 180))
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        return output.toByteArray()
    }

    companion object {
        private const val TEST_KEY = "test-image-chat-key-0012"
    }
}
