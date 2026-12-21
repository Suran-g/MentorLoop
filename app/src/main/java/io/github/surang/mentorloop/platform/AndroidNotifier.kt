package io.github.surang.mentorloop.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.surang.mentorloop.MainActivity
import io.github.surang.mentorloop.R

/**
 * Real Android local notification implementation. One channel is used for all mentor check-ins;
 * tapping a notification opens [MainActivity] with the persisted chat message id so the root
 * navigates to Chat at that message, including from a cold start.
 */
class AndroidNotifier(context: Context) : Notifier {
    private val appContext = context.applicationContext
    private val notificationManager =
        appContext.getSystemService(NotificationManager::class.java)

    override fun ensureChannel() {
        val manager = notificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = appContext.getString(R.string.notification_channel_description)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    override fun notifyCheckin(checkinId: String, messageId: Long, title: String, body: String) {
        val manager = notificationManager ?: return
        ensureChannel()
        val notificationId = checkinId.hashCode()
        val contentIntent = buildContentIntent(checkinId = checkinId, messageId = messageId)
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title.ifBlank { appContext.getString(R.string.notification_checkin_title) })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(contentIntent)
            .build()
        runCatching { manager.notify(notificationId, notification) }
    }

    override fun cancel(checkinId: String) {
        notificationManager?.cancel(checkinId.hashCode())
    }

    override fun cancelAll() {
        notificationManager?.cancelAll()
    }

    private fun buildContentIntent(checkinId: String, messageId: Long): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            action = NotificationDeepLink.ACTION_OPEN_CHAT_MESSAGE
            if (messageId > 0L) {
                putExtra(NotificationDeepLink.EXTRA_CHAT_MESSAGE_ID, messageId)
            }
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val requestCode = if (messageId > 0L) messageId.hashCode() else checkinId.hashCode()
        return PendingIntent.getActivity(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "mentorloop_checkins"
    }
}
