package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SupervisionTicket10SeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val containers = mutableListOf<TestAppContainer>()
    private val today = LocalDate.of(2026, 12, 20)

    @After
    fun tearDown() {
        containers.forEach { runCatching { it.shutdown() } }
        containers.clear()
    }

    private fun newContainer(
        planStore: SupervisionPlanStore? = null,
        scheduleStore: SupervisionScheduleStore? = null,
        messageStore: MessageStore? = null,
    ): TestAppContainer = TestAppContainer(
        planStore = planStore,
        scheduleStore = scheduleStore,
        messageStore = messageStore,
    ).also { containers += it }

    private fun planWithCheckin(
        draft: String,
        scheduledTime: LocalTime = LocalTime.of(8, 10),
        windowStart: LocalTime = LocalTime.of(8, 0),
        windowEnd: LocalTime = LocalTime.of(9, 0),
    ): SupervisionPlan = SupervisionPlan(
        date = today,
        generatedAt = 1000L,
        source = PlanSource.Fallback,
        status = PlanStatus.Active,
        checkins = listOf(
            SupervisionCheckin(
                windowStart = windowStart,
                windowEnd = windowEnd,
                scheduledTime = scheduledTime,
                intent = CheckinIntent.Plan,
                draft = draft,
                status = CheckinStatus.Scheduled,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        ),
        createdAt = 1000L,
        updatedAt = 1000L,
    )

    private fun waitForTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun waitForNoTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                false
            }.getOrDefault(true)
        }
    }

    private fun waitForText(text: String, substring: Boolean = true, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
        }
    }

    private fun waitForNoText(text: String, substring: Boolean = true, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isEmpty()
            }.getOrDefault(true)
        }
    }

    private fun waitForPlan(
        container: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (SupervisionPlan?) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking {
                    predicate(container.supervisionPlanStore.loadPlan(container.clock.localDate()))
                }
            }.getOrDefault(false)
        }
    }

    private fun assertTextExists(text: String, substring: Boolean = false) {
        val nodes = composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes()
        assertTrue("Expected text containing '$text' to exist", nodes.isNotEmpty())
    }

    private fun replaceField(tag: String, value: String) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
            .performTextReplacement(value)
    }

    private fun scrollClick(tag: String) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
            .performClick()
    }

    @Test
    fun todayPlanCardShowsRandomScheduledTimesInsteadOfUnscheduledStatus() {
        val container = newContainer(planStore = InMemorySupervisionPlanStore())
        container.random.enqueue(555, 1260) // 09:15 and 21:00 absolute minute-of-day
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("09:15")
        waitForText("21:00")
        waitForPlan(container) { plan ->
            plan?.checkins?.size == 2 &&
                plan.checkins.all {
                    it.status == CheckinStatus.Scheduled &&
                        it.scheduledTime != null &&
                        !it.scheduledTime!!.isBefore(it.windowStart) &&
                        it.scheduledTime!!.isBefore(it.windowEnd)
                }
        }
        val persisted = runBlocking { container.supervisionPlanStore.loadPlan(today) }
        assertNotNull(persisted)
        assertEquals(
            listOf(LocalTime.of(9, 15), LocalTime.of(21, 0)),
            persisted!!.checkins.map { it.scheduledTime },
        )
        assertTrue(composeRule.onAllNodesWithText("已排程").fetchSemanticsNodes().size == 2)
        assertEquals(2, container.reminderScheduler.scheduled.size)
        assertEquals(
            java.time.Instant.parse("2026-12-20T14:00:00Z"),
            container.reminderScheduler.nightlyTriggerAt,
        )
        assertTrue(container.reminderScheduler.periodicMaintenanceScheduled)
    }

    @Test
    fun settingsSupervisionValidationPauseResumePersistAndReflectOnToday() {
        val container = newContainer(planStore = InMemorySupervisionPlanStore())
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForPlan(container) { plan ->
            plan?.checkins?.all { it.status == CheckinStatus.Scheduled && it.scheduledTime != null } == true
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        scrollClick(MentorLoopTestTags.SETTINGS_SUPERVISION_TOGGLE)
        composeRule.waitUntil(5_000) {
            runBlocking { container.supervisionScheduleStore.schedule.first().paused }
        }
        assertTrue(container.reminderScheduler.scheduled.isEmpty())
        assertNull(container.reminderScheduler.nightlyTriggerAt)

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        waitForTag(MentorLoopTestTags.TODAY_PAUSED_NOTE)
        assertTextExists("督导已暂停", substring = true)
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_CARD).assertExists()

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        scrollClick(MentorLoopTestTags.SETTINGS_SUPERVISION_TOGGLE)
        composeRule.waitUntil(5_000) {
            runBlocking { !container.supervisionScheduleStore.schedule.first().paused }
        }
        composeRule.waitUntil(5_000) { container.reminderScheduler.scheduled.isNotEmpty() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForNoTag(MentorLoopTestTags.TODAY_PAUSED_NOTE)

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        scrollClick(MentorLoopTestTags.SETTINGS_SUPERVISION_EDIT)
        waitForTag(MentorLoopTestTags.SETTINGS_SUPERVISION_SAVE)

        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_MORNING_END, "07:35")
        scrollClick(MentorLoopTestTags.SETTINGS_SUPERVISION_SAVE)
        waitForText("至少需要 10 分钟")
        assertEquals(
            SupervisionSchedule(),
            runBlocking { container.supervisionScheduleStore.schedule.first() },
        )

        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_MORNING_END, "09:30")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_EVENING_START, "09:00")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_EVENING_END, "10:30")
        scrollClick(MentorLoopTestTags.SETTINGS_SUPERVISION_SAVE)
        waitForText("不能相互重叠")
        assertEquals(
            SupervisionSchedule(),
            runBlocking { container.supervisionScheduleStore.schedule.first() },
        )

        composeRule.onNodeWithTag(MentorLoopTestTags.supervisionCountTag(3))
            .performScrollTo()
            .performClick()
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_MORNING_START, "07:00")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_MORNING_END, "08:00")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_EVENING_START, "20:00")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_EVENING_END, "21:00")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_QUIET_START, "22:00")
        replaceField(MentorLoopTestTags.SETTINGS_SUPERVISION_QUIET_END, "06:30")
        scrollClick(MentorLoopTestTags.SETTINGS_SUPERVISION_SAVE)

        composeRule.waitUntil(8_000) {
            runBlocking {
                val saved = container.supervisionScheduleStore.schedule.first()
                saved.checkinsPerDay == 3 &&
                    saved.morningWindow == CheckinWindow(LocalTime.of(7, 0), LocalTime.of(8, 0)) &&
                    saved.middayWindow == CheckinWindow(LocalTime.of(12, 30), LocalTime.of(14, 0)) &&
                    saved.eveningWindow == CheckinWindow(LocalTime.of(20, 0), LocalTime.of(21, 0)) &&
                    saved.quietHours == QuietHours(LocalTime.of(22, 0), LocalTime.of(6, 30)) &&
                    !saved.paused
            }
        }
        waitForText("每日 3 次问候", substring = true)
        waitForText("22:00–06:30", substring = true)
    }

    @Test
    fun permissionGuidanceExplainsFallbackShowsStatusAndRechecks() {
        val container = newContainer()
        container.permissions.notificationsGranted = false
        container.permissions.exactAlarmsGranted = false
        container.permissions.batteryOptimizationIgnored = false
        composeRule.setContent {
            MentorLoopRoot(container = container)
        }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        assertTextExists("未授权 · 使用近似时间")
        assertTextExists("退回近似时间调度", substring = true)
        assertTextExists("主动问候仍会生成并保存在应用内对话中", substring = true)

        scrollClick(MentorLoopTestTags.permissionOemGuideTag("settings"))
        waitForText("小米 / Redmi", substring = true)
        assertTextExists("小米 / Redmi", substring = true)
        assertTextExists("华为 / 荣耀", substring = true)
        assertTextExists("OPPO / 一加 / realme", substring = true)
        assertTextExists("vivo / iQOO", substring = true)
        assertTextExists("没有服务器或 FCM 推送兜底", substring = true)
        composeRule.onNodeWithText("知道了").performScrollTo().performClick()
        waitForNoText("小米 / Redmi", substring = true)

        scrollClick(MentorLoopTestTags.permissionNotificationsRequestTag("settings"))
        waitForNoTag(MentorLoopTestTags.permissionNotificationsRequestTag("settings"))
        assertEquals(listOf(true), container.permissionActions.requestedNotifications)

        // External system-settings change followed by explicit re-check updates status.
        container.permissions.exactAlarmsGranted = true
        scrollClick(MentorLoopTestTags.permissionExactRecheckTag("settings"))
        waitForNoTag(MentorLoopTestTags.permissionExactRequestTag("settings"))
        waitForNoText("未授权 · 使用近似时间")

        scrollClick(MentorLoopTestTags.permissionBatteryRequestTag("settings"))
        waitForNoTag(MentorLoopTestTags.permissionBatteryRequestTag("settings"))
        assertTextExists("已豁免电池优化")
    }

    @Test
    fun onboardingPermissionsStepShowsRealStatusAndSkippingDoesNotBlock() {
        val container = newContainer(planStore = InMemorySupervisionPlanStore())
        container.permissions.notificationsGranted = false
        container.permissions.exactAlarmsGranted = false
        composeRule.setContent {
            MentorLoopRoot(container = container, startWithOnboarding = true)
        }

        waitForTag(MentorLoopTestTags.ONBOARDING_SCREEN)
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForText("接入你的模型")
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForText("选择导师的语气")
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForText("让问候准时到达")
        waitForTag(MentorLoopTestTags.permissionNotificationsRequestTag("onboarding"))
        assertTextExists("未授权 · 使用近似时间")
        assertTextExists("退回近似时间调度", substring = true)

        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_NEXT).performClick()
        waitForText("准备好了。")
        composeRule.onNodeWithTag(MentorLoopTestTags.ONBOARDING_FINISH).performClick()
        waitForTag(MentorLoopTestTags.TODAY_SCREEN)
        assertFalse(container.permissions.notificationsGranted)
        assertFalse(container.permissions.exactAlarmsGranted)
    }

    @Test
    fun notificationContentDeepLinkOpensChatAtMessageColdAndWarmStarts() {
        val granted = newContainer(
            planStore = InMemorySupervisionPlanStore(
                listOf(planWithCheckin(draft = "通知深链里的导师消息")),
            ),
        )
        val checkin = runBlocking { granted.supervisionPlanStore.loadPlan(today)!!.checkins.single() }
        runBlocking { granted.supervisionEngine.onCheckinAlarm(checkin.id.toString()) }
        val notification = granted.notifier.notifications.single()
        val target = runBlocking { granted.messageStore.messages.first().single() }
        assertEquals("通知深链里的导师消息", notification.body)
        assertEquals("导师问候", notification.title)
        assertEquals(target.id, notification.messageId)
        assertTrue(target.isProactive)

        val laterMessages = runBlocking {
            (1..12).map { index ->
                granted.messageStore.append(
                    ChatMessage(
                        role = if (index % 2 == 0) ChatRole.Mentor else ChatRole.User,
                        content = "后续消息 $index",
                        status = MessageStatus.Sent,
                        timestamp = 1_700_000_000_000L + index,
                    ),
                )
            }
        }
        // A fresh container with the same persisted chat simulates a cold start.
        val cold = newContainer(messageStore = granted.messageStore)
        var openTarget by mutableStateOf<Long?>(notification.messageId)
        composeRule.setContent {
            MentorLoopRoot(
                container = cold,
                openChatMessageId = openTarget,
                onOpenChatMessageConsumed = { openTarget = null },
            )
        }

        waitForTag(MentorLoopTestTags.CHAT_SCREEN)
        waitForTag(MentorLoopTestTags.chatMessageHighlightTag(target.id))
        assertTextExists("通知深链里的导师消息")
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).assertIsSelected()

        // Warm deep link to another message updates the scroll target while Chat is open.
        val newer = laterMessages.first()
        composeRule.runOnUiThread { openTarget = newer.id }
        waitForTag(MentorLoopTestTags.chatMessageHighlightTag(newer.id))
        assertTextExists("后续消息 1")
    }

    @Test
    fun notificationDeniedProactiveMessageStillVisibleInChatUi() {
        val container = newContainer(
            planStore = InMemorySupervisionPlanStore(
                listOf(planWithCheckin(draft = "拒绝通知也要在对话里看到")),
            ),
        )
        container.permissions.notificationsGranted = false
        val checkin = runBlocking { container.supervisionPlanStore.loadPlan(today)!!.checkins.single() }
        runBlocking { container.supervisionEngine.onCheckinAlarm(checkin.id.toString()) }
        assertTrue(container.notifier.notifications.isEmpty())
        assertEquals(
            "拒绝通知也要在对话里看到",
            runBlocking { container.messageStore.messages.first().single().content },
        )

        composeRule.setContent {
            MentorLoopRoot(container = container)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_SCREEN)
        waitForText("拒绝通知也要在对话里看到")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST).assertIsDisplayed()
    }
}
