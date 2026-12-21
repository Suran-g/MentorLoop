package io.github.surang.mentorloop.platform

import android.content.Intent

/**
 * Intent contract shared by the notifier and MainActivity for opening a specific chat message.
 */
object NotificationDeepLink {
    const val ACTION_OPEN_CHAT_MESSAGE =
        "io.github.surang.mentorloop.action.OPEN_CHAT_MESSAGE"
    const val EXTRA_CHAT_MESSAGE_ID = "chat_message_id"

    fun messageIdFrom(intent: Intent?): Long? {
        val raw = intent?.getLongExtra(EXTRA_CHAT_MESSAGE_ID, -1L) ?: -1L
        return raw.takeIf { it > 0L }
    }
}
