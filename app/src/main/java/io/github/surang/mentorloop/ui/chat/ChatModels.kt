package io.github.surang.mentorloop.ui.chat

import io.github.surang.mentorloop.ai.ConnectionErrorCategory

data class ChatErrorNotice(
    val category: ConnectionErrorCategory,
    val httpStatus: Int? = null,
)
