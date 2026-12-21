package io.github.surang.mentorloop

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MentorLoopRootSmokeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var container: TestAppContainer

    @Before
    fun setUp() {
        // Empty plan store exercises real first-open fallback generation on Today.
        container = TestAppContainer(planStore = InMemorySupervisionPlanStore())
    }

    @After
    fun tearDown() {
        container.shutdown()
    }

    @Test
    fun todayScreenRendersIdentityPlanAndTodosFromTestContainer() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithText("MentorLoop").assertIsDisplayed()
        composeRule.onNodeWithText("你的 AI 导师").assertIsDisplayed()

        // Dates and greeting come from the injected fake clock (2026-12-20 08:10 Asia/Shanghai).
        composeRule.onNodeWithText("12月 · 2026").assertIsDisplayed()
        composeRule.onNodeWithText("星期日").assertIsDisplayed()
        composeRule.onNodeWithText("早上好。").assertIsDisplayed()

        composeRule.onNodeWithText("今日督导").assertIsDisplayed()
        composeRule.waitUntil(8_000) {
            runCatching {
                composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_CARD).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText("基础方案").assertExists()
        composeRule.onNodeWithText("07:30 – 09:30").assertExists()
        composeRule.onNodeWithText("20:30 – 22:30").assertExists()
        composeRule.onNodeWithText("计划").assertExists()
        composeRule.onNodeWithText("回顾").assertExists()
        assertTrue(composeRule.onAllNodesWithText("已排程").fetchSemanticsNodes().size == 2)
        composeRule.onNodeWithText("先花 10 分钟", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_TODO_LIST).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("今天没有到期的待办")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("订正概率论第 3 章错题").assertDoesNotExist()
        composeRule.onNodeWithText("1 / 5").assertDoesNotExist()
        composeRule.onNodeWithText("0 / 0").assertExists()
    }

    @Test
    fun bottomNavigationSwitchesAcrossAllTopLevelDestinations() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).assertIsSelected()
        composeRule.onNodeWithText("和导师聊聊").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).assertIsSelected()
        composeRule.onNodeWithText("你的学习目标").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).assertIsSelected()
        composeRule.onNodeWithText("设置与偏好").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).assertIsSelected()
        composeRule.onNodeWithText("早上好。").assertIsDisplayed()
    }

    @Test
    fun todayQuickEntryOpensChatDestination() {
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_OPEN_CHAT)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("和导师聊聊").assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).assertIsSelected()
    }

    @Test
    fun darkThemeRendersTodayAndPlaceholders() {
        composeRule.setContent {
            MentorLoopRoot(container = container, darkTheme = true)
        }

        composeRule.onNodeWithText("MentorLoop").assertIsDisplayed()
        composeRule.onNodeWithText("今日督导").assertIsDisplayed()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithText("设置与偏好").assertIsDisplayed()
    }
}
