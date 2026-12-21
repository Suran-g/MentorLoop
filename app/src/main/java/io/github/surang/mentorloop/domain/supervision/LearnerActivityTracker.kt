package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.platform.AppClock
import java.time.Duration
import java.time.Instant

/**
 * Tracks recent learner chat activity so check-in delivery can be delayed while a conversation
 * is actively happening and follow-ups can be suppressed after the learner responds. Shared
 * through the app container between the chat UI, the scheduling engine, and tests.
 */
class LearnerActivityTracker(
    private val clock: AppClock,
) {
    private val lock = Any()
    private var lastActivityAt: Instant? = null
    private var streaming: Boolean = false

    fun recordLearnerActivity(at: Instant = clock.now()) {
        synchronized(lock) {
            val current = lastActivityAt
            if (current == null || at.isAfter(current)) {
                lastActivityAt = at
            }
        }
    }

    fun recordChatActivity(at: Instant = clock.now()) = recordLearnerActivity(at)

    fun setChatStreaming(active: Boolean) {
        synchronized(lock) {
            streaming = active
        }
    }

    fun lastLearnerActivityAt(): Instant? = synchronized(lock) { lastActivityAt }

    fun isActivelyChatting(now: Instant = clock.now()): Boolean {
        val last = synchronized(lock) {
            if (streaming) return true
            lastActivityAt
        } ?: return false
        if (last.isAfter(now)) return true
        return Duration.between(last, now) < ACTIVE_CHAT_WINDOW
    }

    fun clear() {
        synchronized(lock) {
            lastActivityAt = null
            streaming = false
        }
    }

    companion object {
        val ACTIVE_CHAT_WINDOW: Duration = Duration.ofMinutes(10)
    }
}
