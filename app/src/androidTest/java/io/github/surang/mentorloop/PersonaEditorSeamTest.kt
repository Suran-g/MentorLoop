package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.DEFAULT_SAFETY_BOUNDARIES
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersonaEditorSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var container: TestAppContainer? = null

    @After
    fun tearDown() {
        runCatching { container?.shutdown() }
    }

    private fun newContainer(
        settingsStore: InMemoryProviderSettingsStore? = null,
        profileStore: InMemoryMentorProfileStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        apiKeyStore = apiKeyStore ?: InMemoryApiKeyStore(),
    ).also { container = it }

    @Test
    fun settingsPresetApplyCopyEditAndBlankPersona() {
        val testContainer = newContainer()
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()

        // Strict Coach is the default active profile.
        composeRule.onNodeWithTag("settings-persona-strictcoach").performScrollTo().assertIsSelected()
        assertEquals("严格教练", editableText("settings-persona-name"))
        waitForEditableText("settings-persona-name", "严格教练")

        // Applying another preset updates every structured field and the live preview.
        composeRule.onNodeWithTag("settings-persona-gentlesenior").performScrollTo().performClick()
        waitForEditableText("settings-persona-name", "温和学长")
        assertEquals("学长", editableText("settings-persona-relationship"))
        assertEquals("严格度 2 / 5", nodeText("settings-persona-strictness-value"))
        composeRule.onNodeWithTag("settings-persona-gentlesenior").assertIsSelected()
        waitForText("settings-persona-preview", "温和学长")
        val presetPreview = nodeText("settings-persona-preview")
        assertTrue(presetPreview.contains("慢慢来，先把这一步做好"))
        assertTrue(presetPreview.contains("卡住的地方很正常"))
        assertTrue(presetPreview.contains("不羞辱"))

        // Editing structured fields updates the preview live.
        replaceField("settings-persona-name", "我的学长")
        waitForText("settings-persona-preview", "我的学长")
        assertTrue(nodeText("settings-persona-preview").contains("我的学长"))

        // Copying the preset produces an editable copy and reports the action.
        composeRule.onNodeWithTag("settings-persona-copy-preset").performScrollTo().performClick()
        waitForText("settings-persona-notice", "已复制预设「温和学长」")
        assertEquals("温和学长", editableText("settings-persona-name"))
        waitForText("settings-persona-preview", "温和学长")
        assertFalse(nodeText("settings-persona-preview").contains("我的学长"))

        // Creating a blank persona clears all structured text fields but keeps default safety.
        composeRule.onNodeWithTag("settings-persona-blank").performScrollTo().performClick()
        waitForText("settings-persona-notice", "已创建空白人格")
        listOf(
            "name",
            "relationship",
            "personality",
            "speaking-style",
            "catchphrases",
            "banned-words",
            "sample-messages",
            "identity-note",
        ).forEach { field ->
            assertEquals("", editableText("settings-persona-$field"))
        }
        waitForText("settings-persona-preview-summary", "示例消息：0 条")
        val blankSummary = nodeText("settings-persona-preview-summary")
        assertTrue(blankSummary.contains("身份说明：未填写"))
        assertTrue(blankSummary.contains("安全边界：3 条（默认）"))
        val blankPreview = nodeText("settings-persona-preview")
        assertTrue(blankPreview.contains("【安全边界】"))
        assertTrue(blankPreview.contains("不羞辱"))
        assertFalse(blankPreview.contains("温和学长"))
    }

    @Test
    fun settingsStructuredFieldsAndIdentityNoteDrivePreviewAndPersist() {
        val testContainer = newContainer()
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag("settings-persona-blank").performScrollTo().performClick()

        replaceField("settings-persona-name", "阿澄")
        replaceField("settings-persona-relationship", "学习搭子")
        replaceField("settings-persona-personality", "冷静、幽默")
        composeRule.onNodeWithTag("settings-persona-strictness-5").performScrollTo().performClick()
        waitForText("settings-persona-strictness-value", "5 / 5")
        replaceField("settings-persona-speaking-style", "先鼓励，再给具体下一步")
        replaceField("settings-persona-catchphrases", "先完成五分钟\n今天也算赢")
        replaceField("settings-persona-banned-words", "废物\n摆烂")
        replaceField(
            "settings-persona-sample-messages",
            "来，先把书翻到昨天那一页。\n你卡住的地方，我们一起拆开看看。",
        )
        replaceField("settings-persona-identity-note", "如果被问到，就说你是我的学习搭子。")

        waitForText("settings-persona-preview", "阿澄")
        val preview = nodeText("settings-persona-preview")
        listOf(
            "阿澄",
            "学习搭子",
            "冷静、幽默",
            "严格度：5 / 5",
            "先鼓励，再给具体下一步",
            "先完成五分钟",
            "今天也算赢",
            "废物",
            "摆烂",
            "来，先把书翻到昨天那一页。",
            "你卡住的地方，我们一起拆开看看。",
            "如果被问到，就说你是我的学习搭子。",
            "不羞辱",
            "焦虑",
            "医疗",
            "法律",
        ).forEach { expected ->
            assertTrue("Preview should contain structural value: $expected", preview.contains(expected))
        }
        assertFalse(preview.contains("承认"))
        assertFalse(preview.contains("否认"))
        assertFalse(preview.contains("不是真人"))
        assertFalse(
            Regex("(?<![A-Za-z])AI(?![A-Za-z])", RegexOption.IGNORE_CASE).containsMatchIn(preview),
        )

        val summary = nodeText("settings-persona-preview-summary")
        assertTrue(summary.contains("人格块：由结构化字段实时生成"))
        assertTrue(summary.contains("示例消息：2 条"))
        assertTrue(summary.contains("身份说明：已填写，会加入提示词"))
        assertTrue(summary.contains("安全边界：3 条（默认）"))
        assertTrue(summary.contains("原始覆盖：未启用"))

        composeRule.onNodeWithTag("settings-persona-save").performScrollTo().performClick()
        waitForText("settings-persona-save-status", "人格已保存")
        val saved = runBlocking { testContainer.mentorProfileStore.profile.first() }
        assertEquals("阿澄", saved.name)
        assertEquals("学习搭子", saved.relationship)
        assertEquals("冷静、幽默", saved.personality)
        assertEquals(5, saved.strictness)
        assertEquals("先鼓励，再给具体下一步", saved.speakingStyle)
        assertEquals("先完成五分钟\n今天也算赢", saved.catchphrases)
        assertEquals("废物\n摆烂", saved.bannedWords)
        assertEquals(
            "来，先把书翻到昨天那一页。\n你卡住的地方，我们一起拆开看看。",
            saved.sampleMessages,
        )
        assertEquals("如果被问到，就说你是我的学习搭子。", saved.identityNote)
        assertEquals("", saved.rawPromptOverride)
        assertEquals(DEFAULT_SAFETY_BOUNDARIES, saved.safetyBoundaries)
        assertEquals(MentorPresetOrigin.Custom, saved.presetOrigin)
        assertTrue(saved.updatedAt > 0L)
    }

    @Test
    fun advancedModeEditsSafetyAndRawOverrideThenClearingRestoresStructuredPersona() {
        val testContainer = newContainer()
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()

        replaceField("settings-persona-name", "保留的名字")
        replaceField("settings-persona-sample-messages", "保留的示例")
        replaceField("settings-persona-identity-note", "保留的身份说明")
        waitForText("settings-persona-preview", "保留的名字")

        // Advanced controls are hidden until the toggle is on.
        composeRule.onNodeWithTag("settings-persona-raw-override").assertDoesNotExist()
        composeRule.onNodeWithTag("settings-persona-safety-boundaries").assertDoesNotExist()

        composeRule.onNodeWithTag("settings-persona-advanced-toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings-persona-safety-boundaries").performScrollTo().assertExists()
        val defaultSafety = editableText("settings-persona-safety-boundaries")
        assertTrue(defaultSafety.contains("不羞辱"))
        assertTrue(defaultSafety.contains("医疗"))
        assertTrue(defaultSafety.contains("法律"))

        replaceField("settings-persona-safety-boundaries", "只鼓励，不比较\n不提供医疗建议")
        replaceField("settings-persona-raw-override", "这是高级覆盖的人格指令。")
        waitForText("settings-persona-preview", "这是高级覆盖的人格指令。")
        waitForText("settings-persona-preview-source", "原始提示词覆盖")

        val overriddenPrompt = nodeText("settings-persona-preview")
        assertFalse(overriddenPrompt.contains("保留的名字"))
        assertFalse(overriddenPrompt.contains("保留的示例"))
        assertFalse(overriddenPrompt.contains("保留的身份说明"))
        assertTrue(overriddenPrompt.contains("只鼓励，不比较"))
        assertTrue(overriddenPrompt.contains("不提供医疗建议"))
        assertFalse(overriddenPrompt.contains("不羞辱"))

        // Structured values remain preserved in the UI while the override is active.
        assertEquals("保留的名字", editableText("settings-persona-name"))
        assertEquals("保留的示例", editableText("settings-persona-sample-messages"))
        assertEquals("保留的身份说明", editableText("settings-persona-identity-note"))
        val overriddenSummary = nodeText("settings-persona-preview-summary")
        assertTrue(overriddenSummary.contains("结构化字段仍保留"))
        assertTrue(overriddenSummary.contains("身份说明：已填写但被原始覆盖替换"))
        assertTrue(overriddenSummary.contains("原始覆盖：已启用"))
        assertTrue(overriddenSummary.contains("安全边界：2 条（已自定义）"))

        // Clearing the override restores the prompt generated from structured fields.
        composeRule.onNodeWithTag("settings-persona-clear-override").performScrollTo().performClick()
        waitForText("settings-persona-preview", "保留的名字")
        waitForText("settings-persona-preview-source", "结构化人格")
        val restoredPrompt = nodeText("settings-persona-preview")
        assertFalse(restoredPrompt.contains("这是高级覆盖的人格指令。"))
        assertTrue(restoredPrompt.contains("保留的名字"))
        assertTrue(restoredPrompt.contains("保留的示例"))
        assertTrue(restoredPrompt.contains("保留的身份说明"))
        assertTrue(restoredPrompt.contains("只鼓励，不比较"))
        assertEquals("", editableText("settings-persona-raw-override"))
        assertEquals("保留的名字", editableText("settings-persona-name"))
    }

    @Test
    fun personaChangePreservesProviderSettingsAndSurvivesRestart() {
        val sharedSettings = InMemoryProviderSettingsStore(
            ProviderSettings(
                preset = ProviderPreset.Qwen,
                baseUrl = "https://example.test/v1",
                model = "qwen-max",
            ),
        )
        val sharedKeys = InMemoryApiKeyStore("test-provider-key-keep")
        val sharedProfile = InMemoryMentorProfileStore()
        val first = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            apiKeyStore = sharedKeys,
        )
        var activeContainer by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = activeContainer)
            }
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        assertEquals("https://example.test/v1", editableText("settings-api-url"))
        assertEquals("qwen-max", editableText("settings-model"))

        composeRule.onNodeWithTag("settings-persona-gentlesenior").performScrollTo().performClick()
        replaceField("settings-persona-name", "重启后仍是我")
        replaceField("settings-persona-sample-messages", "重启后仍然记得的示例")
        composeRule.onNodeWithTag("settings-persona-save").performScrollTo().performClick()
        waitForText("settings-persona-save-status", "人格已保存")

        // Switching/editing the persona must not wipe provider settings or the stored key.
        val expectedSettings = ProviderSettings(
            preset = ProviderPreset.Qwen,
            baseUrl = "https://example.test/v1",
            model = "qwen-max",
        )
        assertEquals(expectedSettings, runBlocking { sharedSettings.settings.first() })
        assertEquals("test-provider-key-keep", runBlocking { sharedKeys.load() })

        // Simulate an app restart with a freshly created container sharing persistent stores.
        val second = TestAppContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            apiKeyStore = sharedKeys,
        )
        composeRule.runOnUiThread {
            activeContainer = second
            generation += 1
        }
        container = second
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForEditableText("settings-persona-name", "重启后仍是我")
        waitForText("settings-persona-preview", "重启后仍然记得的示例")
        composeRule.onNodeWithTag("settings-provider-qwen").assertIsSelected()
        assertEquals("https://example.test/v1", editableText("settings-api-url"))
        assertEquals("qwen-max", editableText("settings-model"))
        assertEquals(expectedSettings, runBlocking { sharedSettings.settings.first() })
        assertEquals("test-provider-key-keep", runBlocking { sharedKeys.load() })
    }

    @Test
    fun onboardingPersonaStepEditsPreviewSavesAndFeedsReadyStep() {
        val testContainer = newContainer()
        composeRule.setContent {
            MentorLoopRoot(container = testContainer, startWithOnboarding = true)
        }

        // The app-level AI disclosure stays separate and visible on the welcome step.
        composeRule.onNodeWithText("AI 与隐私披露").assertIsDisplayed()
        composeRule.onNodeWithText("导师由 AI 模型生成，不是真人。").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithText("接入你的模型").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForDisplayedText("选择导师的语气")

        composeRule.onNodeWithTag("onboarding-persona-humorousbuddy")
            .performScrollTo()
            .performClick()
        waitForEditableText("onboarding-persona-name", "幽默伙伴")
        replaceField("onboarding-persona-name", "小芽")
        replaceField(
            "onboarding-persona-sample-messages",
            "今天先完成一件小事，好吗？\n我在这里陪你。",
        )
        replaceField("onboarding-persona-identity-note", "以学习伙伴的身份介绍自己")

        waitForText("onboarding-persona-preview", "小芽")
        val preview = nodeText("onboarding-persona-preview")
        listOf(
            "小芽",
            "今天先完成一件小事，好吗？",
            "我在这里陪你。",
            "以学习伙伴的身份介绍自己",
            "不羞辱",
            "焦虑",
            "医疗",
            "法律",
        ).forEach { expected ->
            assertTrue("Onboarding preview should contain: $expected", preview.contains(expected))
        }
        assertFalse(preview.contains("承认"))
        assertFalse(preview.contains("否认"))
        assertFalse(preview.contains("不是真人"))
        val summary = nodeText("onboarding-persona-preview-summary")
        assertTrue(summary.contains("示例消息：2 条"))
        assertTrue(summary.contains("身份说明：已填写，会加入提示词"))

        // Next persists the edited persona before moving to the permissions step.
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForDisplayedText("让问候准时到达")
        val saved = runBlocking { testContainer.mentorProfileStore.profile.first() }
        assertEquals("小芽", saved.name)
        assertEquals("以学习伙伴的身份介绍自己", saved.identityNote)
        assertEquals(
            "今天先完成一件小事，好吗？\n我在这里陪你。",
            saved.sampleMessages,
        )
        assertEquals(MentorPresetOrigin.HumorousBuddy, saved.presetOrigin)

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForDisplayedText("准备好了。")
        composeRule.onNodeWithText("「小芽」").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_FINISH).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()
    }

    private fun replaceField(tag: String, value: String) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
            .performTextReplacement(value)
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

    private fun waitForEditableText(tag: String, expected: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { editableText(tag) == expected }.getOrDefault(false)
        }
    }

    private fun waitForDisplayedText(expected: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
    }
}
