package io.github.surang.mentorloop

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppShellSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var container: TestAppContainer

    @Before
    fun setUp() {
        container = TestAppContainer()
    }

    @After
    fun tearDown() {
        container.shutdown()
    }

    @Test
    fun navigationAcrossAllFourShellsRendersRepresentativeContent() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("和导师聊聊").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_COMPOSER).assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("你的学习目标").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_TEMPLATE_EXAM)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("设置与偏好").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_REOPEN_ONBOARDING)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()
    }

    @Test
    fun chatScreenShowsEmptyStateComposerAndNoDemoSwitcher() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("和导师聊聊").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_COMPOSER).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ATTACH).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_EMPTY_STATE).assertIsDisplayed()
        composeRule.onNodeWithText("还没有对话").assertIsDisplayed()
        composeRule.onNodeWithText("演示状态").assertDoesNotExist()
        composeRule.onNodeWithText("占位对话").assertDoesNotExist()
    }

    @Test
    fun goalsShellOpensDetailAndShowsTemplatesAndActions() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_TEMPLATE_EXAM)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_TEMPLATE_DAILY)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_EMPTY)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_CREATE)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("goal-editor-title").performTextReplacement("概率论 · 期末复习")
        composeRule.onNodeWithTag("goal-editor-save").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runCatching {
                composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_DETAIL).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText("概率论 · 期末复习").assertIsDisplayed()
        composeRule.onNodeWithText("0 / 0").assertExists()

        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_ADD_TODO)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_EDIT)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_ARCHIVE)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_DELETE)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_DETAIL_BACK)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("你的学习目标")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun onboardingShellCompletesThroughAllStepsIntoToday() {
        composeRule.setContent {
            MentorLoopRoot(container = container, startWithOnboarding = true)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("AI 与隐私披露").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.BOTTOM_BAR).assertDoesNotExist()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithText("接入你的模型").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding-api-key").assertExists()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithText("选择导师的语气").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding-persona-gentlesenior").performClick()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithText("让问候准时到达").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        composeRule.onNodeWithText("准备好了。").assertIsDisplayed()
        composeRule.onNodeWithText("「温和学长」").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_FINISH).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).assertIsSelected()
    }

    @Test
    fun onboardingShellCanBeRevisitedFromSettingsAndSkippedIntoToday() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_REOPEN_ONBOARDING)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.BOTTOM_BAR).assertDoesNotExist()

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_SKIP).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.BOTTOM_BAR).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).assertIsSelected()
    }

    @Test
    fun settingsPrivacyShowsRealDisclosureAndClearDataRequiresConfirmation() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_PRIVACY)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_PRIVACY_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("导师由 AI 模型生成", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("统计分析或遥测", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("导出的 JSON 备份是明文文件", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("知道了").performClick()

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_CLEAR_DATA)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("清除所有数据？").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_CLEAR_CONFIRM).performClick()
        composeRule.waitUntil(5_000) {
            runCatching {
                composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_CLEAR_STATUS)
                    .fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText("已清除所有本地数据与 API Key", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("占位：尚未清除任何真实数据", substring = true)
            .assertDoesNotExist()
    }
}
