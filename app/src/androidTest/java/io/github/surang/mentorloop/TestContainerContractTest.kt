package io.github.surang.mentorloop

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.testing.TestAppContainer
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class TestContainerContractTest {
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
    fun testContainerFakesAdvanceDeterministically() {
        assertEquals(LocalDate.of(2026, 12, 20), container.clock.localDate())
        assertEquals(LocalTime.of(8, 10), container.clock.localDateTime().toLocalTime())

        container.clock.advanceBy(Duration.ofHours(2))
        assertEquals(LocalTime.of(10, 10), container.clock.localDateTime().toLocalTime())

        container.random.enqueue(17, 42)
        assertEquals(17, container.random.nextInt(0, 60))
        assertEquals(42, container.random.nextInt(0, 60))
        assertEquals(listOf(0 until 60, 0 until 60), container.random.requestedRanges)

        container.permissions.notificationsGranted = false
        assertFalse(container.permissions.notificationsGranted)

        val triggerAt = Instant.parse("2026-12-20T13:06:00Z")
        container.reminderScheduler.scheduleCheckin("evening-review", triggerAt)
        assertEquals(1, container.reminderScheduler.scheduled.size)
        assertEquals("evening-review", container.reminderScheduler.scheduled.single().checkinId)
        assertEquals(triggerAt, container.reminderScheduler.scheduled.single().triggerAt)

        container.notifier.ensureChannel()
        container.notifier.notifyCheckin("evening-review", "导师提醒", "今晚一起回顾一下")
        assertTrue(container.notifier.channelEnsured)
        assertEquals(1, container.notifier.notifications.size)
        assertEquals("evening-review", container.notifier.notifications.single().checkinId)
    }

    @Test
    fun fakeOpenAiServerIsWiredIntoTestContainer() = runBlocking {
        container.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"object":"list","data":[{"id":"deepseek-flash","object":"model"}]}"""),
        )

        val result = container.aiGateway.ping(apiKey = "test-key")

        assertTrue(result.isSuccess)
        val request = container.server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("/models", request!!.path)
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
        assertEquals(container.aiProviderConfig.baseUrl, request.requestUrl?.let { "${it.scheme}://${it.host}:${it.port}" })
    }
}
