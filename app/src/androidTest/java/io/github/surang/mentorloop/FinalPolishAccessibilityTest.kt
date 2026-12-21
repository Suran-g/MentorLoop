package io.github.surang.mentorloop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Final polish guards: real About copy, icon-only control labels/touch targets, and core
 * screens that remain usable at a 2.0x system font scale.
 */
@RunWith(AndroidJUnit4::class)
class FinalPolishAccessibilityTest {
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
    fun settingsAboutShowsRealVersionLicenseAndPrivacyPointerWithoutStalePlaceholderCopy() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()

        composeRule.onNodeWithText("0.1.0 · debug 构建")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("io.github.surang.mentorloop")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("MIT License")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("MentorLoop 0.1.0 · 本地优先 · 你的 AI 导师")
            .performScrollTo()
            .assertIsDisplayed()

        assertTrue(composeRule.onAllNodesWithText("M0", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("占位", substring = true).fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_ABOUT_PRIVACY)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_PRIVACY_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("导师由 AI 模型生成", substring = true).assertIsDisplayed()
    }

    @Test
    fun chatIconControlsHaveContentDescriptionsAndAdequateTouchTargets() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_EMPTY_STATE).assertIsDisplayed()

        val attach = composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ATTACH)
        val attachNode = attach.fetchSemanticsNode()
        assertTrue(
            attachNode.config[SemanticsProperties.ContentDescription]
                .any { it.contains("添加图片") },
        )
        val sendNode = composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).fetchSemanticsNode()
        assertTrue(
            sendNode.config[SemanticsProperties.ContentDescription]
                .any { it.contains("发送") },
        )
        val density = composeRule.density.density
        val minPx = 44f * density
        for (node in listOf(attachNode, sendNode)) {
            assertTrue("expected min 44dp width", node.boundsInRoot.width >= minPx - 0.5f)
            assertTrue("expected min 44dp height", node.boundsInRoot.height >= minPx - 0.5f)
        }
    }

    @Test
    fun coreScreensRemainUsableAtDoubleFontScale() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = 2f),
            ) {
                MentorLoopRoot(container = container)
            }
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_CARD)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_EMPTY_STATE).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT).assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        composeRule.onNodeWithText("你的学习目标").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_TEMPLATE_EXAM)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithText("设置与偏好").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_SUPERVISION_EDIT)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_SUPERVISION_QUIET_START)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun goalWriteFailureShowsConsistentErrorState() {
        val failingStore = object : GoalStore by InMemoryGoalStore() {
            override suspend fun create(goal: Goal): Goal = throw IllegalStateException("disk full")
        }
        container.shutdown()
        container = TestAppContainer(goalStore = failingStore)
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_CREATE)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("goal-editor-title").performTextReplacement("写入失败测试")
        composeRule.onNodeWithTag("goal-editor-save").performScrollTo().performClick()
        composeRule.waitUntil(5_000) {
            runCatching {
                composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_ERROR).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_ERROR)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("操作未保存").assertIsDisplayed()
        composeRule.onNodeWithText("知道了").performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_ERROR).assertDoesNotExist()
    }

    @Test
    fun onboardingWelcomeRemainsUsableAtDoubleFontScale() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = 2f),
            ) {
                MentorLoopRoot(container = container, startWithOnboarding = true)
            }
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithText("AI 与隐私披露").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_SKIP).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).assertIsDisplayed()
    }
}
