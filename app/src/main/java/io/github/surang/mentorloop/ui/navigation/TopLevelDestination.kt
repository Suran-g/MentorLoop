package io.github.surang.mentorloop.ui.navigation

import androidx.annotation.StringRes
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ui.MentorLoopTestTags

enum class TopLevelDestination(
    val route: String,
    @param:StringRes val labelRes: Int,
    val testTag: String,
) {
    Today("today", R.string.nav_today, MentorLoopTestTags.NAV_TODAY),
    Chat("chat", R.string.nav_chat, MentorLoopTestTags.NAV_CHAT),
    Goals("goals", R.string.nav_goals, MentorLoopTestTags.NAV_GOALS),
    Settings("settings", R.string.nav_settings, MentorLoopTestTags.NAV_SETTINGS),
}
