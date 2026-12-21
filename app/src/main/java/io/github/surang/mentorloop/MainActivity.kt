package io.github.surang.mentorloop

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.surang.mentorloop.platform.AndroidBackupFileGateway
import io.github.surang.mentorloop.platform.AndroidImagePicker
import io.github.surang.mentorloop.platform.NotificationDeepLink
import io.github.surang.mentorloop.ui.MentorLoopRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var openChatMessageId by mutableStateOf<Long?>(null)
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openChatMessageId = NotificationDeepLink.messageIdFrom(intent)
        val container = (application as MentorLoopApplication).container
        (container.imagePicker as? AndroidImagePicker)?.attach(activityResultRegistry, this)
        (container.backupFiles as? AndroidBackupFileGateway)?.attach(activityResultRegistry, this)
        appScope.launch {
            runCatching { container.supervisionEngine.onAppStarted() }
        }
        setContent {
            MentorLoopRoot(
                container = container,
                openChatMessageId = openChatMessageId,
                onOpenChatMessageConsumed = { openChatMessageId = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val target = NotificationDeepLink.messageIdFrom(intent)
        if (target != null) {
            openChatMessageId = target
        }
    }

    override fun onDestroy() {
        appScope.cancel()
        super.onDestroy()
    }
}
