package io.github.surang.mentorloop.platform

/**
 * Notification boundary for proactive mentor check-ins. The platform implementation creates a
 * single real Android notification channel and deep-links taps to the target chat message,
 * including from a cold start. The three-argument overload is kept for older callers/fakes.
 */
interface Notifier {
    fun ensureChannel()

    fun notifyCheckin(checkinId: String, title: String, body: String) {
        notifyCheckin(checkinId = checkinId, messageId = 0L, title = title, body = body)
    }

    fun notifyCheckin(checkinId: String, messageId: Long, title: String, body: String)

    fun cancel(checkinId: String)

    /** Clears every posted notification, used when all local data is cleared or replaced. */
    fun cancelAll() {}
}

object NoOpNotifier : Notifier {
    override fun ensureChannel() = Unit

    override fun notifyCheckin(checkinId: String, messageId: Long, title: String, body: String) = Unit

    override fun cancel(checkinId: String) = Unit
}
