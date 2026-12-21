package io.github.surang.mentorloop

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ProviderConfigSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var container: TestAppContainer

    @Before
    fun setUp() {
        container = TestAppContainer()
    }

    @After
    fun tearDown() {
        runCatching { container.shutdown() }
    }

    @Test
    fun onboardingApiStepDefaultsToDeepSeekTestsSavesAndClearsKey() {
        val mockBaseUrl = container.server.url("/").toString().trimEnd('/')
        container.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeadersDelay(300, TimeUnit.MILLISECONDS)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"p"}}]}"""),
        )

        composeRule.setContent {
            MentorLoopRoot(container = container, startWithOnboarding = true)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithTag("onboarding-provider-deepseek").assertIsSelected()
        assertEquals("https://api.deepseek.com", editableText("onboarding-api-url"))
        assertEquals("deepseek-flash", editableText("onboarding-model"))

        // Every preset is selectable and fills its own starting point.
        composeRule.onNodeWithTag("onboarding-provider-qwen").performScrollTo().performClick()
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1", editableText("onboarding-api-url"))
        assertEquals("qwen-plus", editableText("onboarding-model"))
        composeRule.onNodeWithTag("onboarding-provider-openai").performScrollTo().performClick()
        assertEquals("https://api.openai.com/v1", editableText("onboarding-api-url"))
        composeRule.onNodeWithTag("onboarding-provider-custom").performScrollTo().performClick()
        assertEquals("", editableText("onboarding-api-url"))
        composeRule.onNodeWithTag("onboarding-provider-deepseek").performScrollTo().performClick()

        // Base URL and model stay editable for the selected preset.
        composeRule.onNodeWithTag("onboarding-api-url")
            .performScrollTo()
            .performTextReplacement(mockBaseUrl)
        composeRule.onNodeWithTag("onboarding-model")
            .performScrollTo()
            .performTextReplacement("deepseek-flash")
        composeRule.onNodeWithTag("onboarding-api-key")
            .performScrollTo()
            .performTextInput(TEST_KEY)

        composeRule.onNodeWithTag("onboarding-test-connection")
            .performScrollTo()
            .performClick()
        waitForText("onboarding-test-status", "正在测试连接")
        waitForText("onboarding-test-status", "连接成功")

        val request = container.server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/chat/completions", request.path)
        assertTrue(request.getHeader("Authorization").orEmpty() == "Bearer $TEST_KEY")
        assertTrue(request.body.readUtf8().contains("\"model\":\"deepseek-flash\""))

        composeRule.onNodeWithTag("onboarding-save").performScrollTo().performClick()
        waitForText("onboarding-save-status", "设置与 API Key 已保存")
        waitForStoredKey(TEST_KEY)
        val savedSettings = runBlocking { container.providerSettingsStore.settings.first() }
        assertEquals(ProviderPreset.DeepSeek, savedSettings.preset)
        assertEquals(mockBaseUrl, savedSettings.baseUrl)
        assertEquals("deepseek-flash", savedSettings.model)
        assertFalse(savedSettings.toString().contains(TEST_KEY))
        assertEquals("", editableText("onboarding-api-key"))
        waitForText("onboarding-key-status", "已保存")

        composeRule.onNodeWithTag("onboarding-clear-key").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { container.apiKeyStore.load() == null }
        }
        waitForText("onboarding-save-status", "已清除")
        waitForText("onboarding-key-status", "尚未保存")
    }

    @Test
    fun onboardingTestConnectionShowsActionableErrorWithoutLeakingKey() {
        val mockBaseUrl = container.server.url("/").toString().trimEnd('/')
        container.server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"message":"Incorrect API key provided: $TEST_KEY"}}"""),
        )

        composeRule.setContent {
            MentorLoopRoot(container = container, startWithOnboarding = true)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithTag("onboarding-api-url")
            .performScrollTo()
            .performTextReplacement(mockBaseUrl)
        composeRule.onNodeWithTag("onboarding-api-key")
            .performScrollTo()
            .performTextInput(TEST_KEY)
        composeRule.onNodeWithTag("onboarding-test-connection")
            .performScrollTo()
            .performClick()

        waitForText("onboarding-test-status", "API Key 无效或未授权（401）")
        val statusText = nodeText("onboarding-test-status")
        assertFalse(statusText.contains(TEST_KEY))
        assertTrue(statusText.contains("401"))
    }

    @Test
    fun settingsApiSectionSavesTestsAndClearsKey() {
        val mockBaseUrl = container.server.url("/").toString().trimEnd('/')
        container.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"p"}}]}"""),
        )

        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag("settings-api-url")
            .performScrollTo()
            .performTextReplacement(mockBaseUrl)
        composeRule.onNodeWithTag("settings-model")
            .performScrollTo()
            .performTextReplacement("custom-model")
        composeRule.onNodeWithTag("settings-api-key")
            .performScrollTo()
            .performTextInput(TEST_KEY)

        composeRule.onNodeWithTag("settings-save").performScrollTo().performClick()
        waitForText("settings-save-status", "设置与 API Key 已保存")
        waitForStoredKey(TEST_KEY)
        assertEquals("", editableText("settings-api-key"))
        val savedSettings = runBlocking { container.providerSettingsStore.settings.first() }
        assertEquals(ProviderPreset.DeepSeek, savedSettings.preset)
        assertEquals(mockBaseUrl, savedSettings.baseUrl)
        assertEquals("custom-model", savedSettings.model)

        composeRule.onNodeWithTag("settings-test-connection")
            .performScrollTo()
            .performClick()
        waitForText("settings-test-status", "连接成功")

        val request = container.server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertTrue(request!!.body.readUtf8().contains("\"model\":\"custom-model\""))
        assertTrue(request.getHeader("Authorization").orEmpty() == "Bearer $TEST_KEY")

        composeRule.onNodeWithTag("settings-clear-key").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { container.apiKeyStore.load() == null }
        }
        waitForText("settings-key-status", "尚未保存")
    }

    @Test
    fun settingsScreenShowsPersistedSettingsWithoutPrefillingStoredKey() {
        container.shutdown()
        container = TestAppContainer(
            settingsStore = InMemoryProviderSettingsStore(
                ProviderSettings(
                    preset = ProviderPreset.Custom,
                    baseUrl = "http://127.0.0.1:9/v1",
                    model = "persisted-model",
                ),
            ),
            apiKeyStore = InMemoryApiKeyStore(TEST_KEY),
        )

        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag("settings-provider-custom").assertIsSelected()
        assertEquals("http://127.0.0.1:9/v1", editableText("settings-api-url"))
        assertEquals("persisted-model", editableText("settings-model"))
        assertEquals("", editableText("settings-api-key"))
        waitForText("settings-key-status", "已保存")
    }

    private fun editableText(tag: String): String {
        val config = composeRule.onNodeWithTag(tag).fetchSemanticsNode().config
        return if (config.contains(SemanticsProperties.EditableText)) {
            config[SemanticsProperties.EditableText].text
        } else {
            ""
        }
    }

    private fun nodeText(tag: String): String {
        val config = composeRule.onNodeWithTag(tag).fetchSemanticsNode().config
        return if (config.contains(SemanticsProperties.Text)) {
            config[SemanticsProperties.Text].joinToString("") { it.text }
        } else {
            ""
        }
    }

    private fun waitForText(tag: String, expectedSubstring: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { nodeText(tag).contains(expectedSubstring) }.getOrDefault(false)
        }
    }

    private fun waitForStoredKey(expected: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { container.apiKeyStore.load() == expected }
        }
    }

    companion object {
        private const val TEST_KEY = "test-api-key-not-for-logs-0001"
    }
}
