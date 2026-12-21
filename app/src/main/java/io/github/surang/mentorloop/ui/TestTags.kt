package io.github.surang.mentorloop.ui

/**
 * Stable UI test tags that form the automation contract for seam-level tests.
 */
object MentorLoopTestTags {
    const val NAV_TODAY = "nav-today"
    const val NAV_CHAT = "nav-chat"
    const val NAV_GOALS = "nav-goals"
    const val NAV_SETTINGS = "nav-settings"
    const val BOTTOM_BAR = "bottom-bar"

    const val TODAY_SCREEN = "today-screen"
    const val TODAY_OPEN_CHAT = "today-open-chat"
    const val TODAY_PLAN_CARD = "today-plan-card"
    const val TODAY_PLAN_LOADING = "today-plan-loading"
    const val TODAY_PLAN_EMPTY = "today-plan-empty"
    const val TODAY_PLAN_ERROR = "today-plan-error"
    const val TODAY_PLAN_GENERATE = "today-plan-generate"
    const val TODAY_PLAN_REGENERATE = "today-plan-regenerate"
    const val TODAY_PLAN_FALLBACK_NOTE = "today-plan-fallback-note"
    const val TODAY_PLAN_ACTION_ERROR = "today-plan-action-error"
    const val TODAY_PAUSED_NOTE = "today-paused-note"
    const val PLAN_EDIT_DIALOG = "plan-edit-dialog"
    const val PLAN_EDIT_START = "plan-edit-start"
    const val PLAN_EDIT_END = "plan-edit-end"
    const val PLAN_EDIT_SAVE = "plan-edit-save"
    const val PLAN_EDIT_ERROR = "plan-edit-error"
    const val TODAY_TODO_LIST = "today-todo-list"
    const val TODAY_ADD_TODO = "today-add-todo"
    const val TODAY_TODOS_EMPTY = "today-todos-empty"
    const val TODAY_TODO_ERROR = "today-todo-error"

    fun todayPlanCheckinTag(index: Int): String = "today-plan-checkin-$index"
    fun todayPlanEditTag(index: Int): String = "today-plan-edit-$index"
    fun planEditIntentTag(intent: io.github.surang.mentorloop.domain.model.CheckinIntent): String =
        "plan-edit-intent-${intent.name.lowercase()}"

    fun todayTodoTag(id: Long): String = "today-todo-$id"
    fun todayTodoEditTag(id: Long): String = "today-todo-edit-$id"
    fun todayTodoDeleteTag(id: Long): String = "today-todo-delete-$id"

    const val CHAT_SCREEN = "chat-screen"
    const val CHAT_LIST = "chat-list"
    const val CHAT_COMPOSER = "chat-composer"
    const val CHAT_INPUT = "chat-input"
    const val CHAT_SEND = "chat-send"
    const val CHAT_STOP = "chat-stop"
    const val CHAT_ATTACH = "chat-attach"
    const val CHAT_IMAGE_PICK_GALLERY = "chat-image-pick-gallery"
    const val CHAT_IMAGE_PICK_CAMERA = "chat-image-pick-camera"
    const val CHAT_IMAGE_PREVIEW = "chat-image-preview"
    const val CHAT_IMAGE_REMOVE = "chat-image-remove"
    const val CHAT_IMAGE_ERROR = "chat-image-error"
    const val CHAT_IMAGE_FULLSCREEN = "chat-image-fullscreen"
    const val CHAT_IMAGE_FULLSCREEN_CLOSE = "chat-image-fullscreen-close"
    const val CHAT_CONFIRM_CARD = "chat-confirm-card"
    const val CHAT_PLAN_UPDATE_CARD = "chat-plan-update-card"
    const val CHAT_PLAN_UPDATE_UNDO = "chat-plan-update-undo"
    const val CHAT_INLINE_ERROR = "chat-inline-error"
    const val CHAT_ERROR_RETRY = "chat-error-retry"
    const val CHAT_EMPTY_STATE = "chat-empty-state"
    const val CHAT_LOADING_STATE = "chat-loading-state"
    const val CHAT_OFFLINE_BANNER = "chat-offline-banner"
    const val CHAT_STREAMING_BUBBLE = "chat-streaming-bubble"
    const val CHAT_DELETE_DIALOG_CONFIRM = "chat-delete-confirm"

    fun chatMessageTag(id: Long): String = "chat-message-$id"
    fun chatImageTag(id: Long): String = "chat-image-$id"
    fun chatMessageHighlightTag(id: Long): String = "chat-message-highlight-$id"
    fun chatCopyTag(id: Long): String = "chat-copy-$id"
    fun chatDeleteTag(id: Long): String = "chat-delete-$id"
    fun chatRetryTag(id: Long): String = "chat-retry-$id"
    fun chatUsageTag(id: Long): String = "chat-usage-$id"
    fun chatConfirmCardTag(id: Long): String = "chat-confirm-card-$id"
    fun chatConfirmAcceptTag(id: Long): String = "chat-confirm-accept-$id"
    fun chatConfirmRejectTag(id: Long): String = "chat-confirm-reject-$id"

    const val GOALS_SCREEN = "goals-screen"
    const val GOAL_DETAIL = "goal-detail"
    const val GOAL_DETAIL_BACK = "goal-detail-back"
    const val GOAL_TEMPLATE_EXAM = "goal-template-exam"
    const val GOAL_TEMPLATE_DAILY = "goal-template-daily"
    const val GOAL_CREATE = "goal-create"
    const val GOAL_EDIT = "goal-edit"
    const val GOAL_ARCHIVE = "goal-archive"
    const val GOAL_ARCHIVE_CONFIRM = "goal-archive-confirm"
    const val GOAL_DELETE = "goal-delete"
    const val GOAL_DELETE_CONFIRM = "goal-delete-confirm"
    const val GOAL_ADD_TODO = "goal-add-todo"
    const val GOALS_EMPTY = "goals-empty"
    const val GOALS_ERROR = "goals-error"
    const val TODO_EDITOR_SAVE = "todo-editor-save"
    const val TODO_DELETE_CONFIRM = "todo-delete-confirm"

    const val SETTINGS_SCREEN = "settings-screen"
    const val SETTINGS_REOPEN_ONBOARDING = "settings-reopen-onboarding"
    const val SETTINGS_PRIVACY = "settings-privacy"
    const val SETTINGS_PRIVACY_DIALOG = "settings-privacy-dialog"
    const val SETTINGS_ABOUT_PRIVACY = "settings-about-privacy"
    const val SETTINGS_CLEAR_DATA = "settings-clear-data"
    const val SETTINGS_CLEAR_CONFIRM = "settings-clear-confirm"
    const val SETTINGS_CLEAR_STATUS = "settings-clear-status"
    const val SETTINGS_EXPORT_JSON = "settings-export-json"
    const val SETTINGS_EXPORT_WARNING_DIALOG = "settings-export-warning-dialog"
    const val SETTINGS_EXPORT_WARNING_CONFIRM = "settings-export-warning-confirm"
    const val SETTINGS_EXPORT_STATUS = "settings-export-status"
    const val SETTINGS_IMPORT_JSON = "settings-import-json"
    const val SETTINGS_IMPORT_STATUS = "settings-import-status"
    const val SETTINGS_IMPORT_ERROR_DIALOG = "settings-import-error-dialog"
    const val SETTINGS_IMPORT_SUMMARY_DIALOG = "settings-import-summary-dialog"
    const val SETTINGS_IMPORT_CONFIRM = "settings-import-confirm"
    const val SETTINGS_IMPORT_SUMMARY_TEXT = "settings-import-summary-text"
    const val SETTINGS_SUPERVISION_TOGGLE = "settings-supervision-toggle"
    const val SETTINGS_SUPERVISION_EDIT = "settings-supervision-edit"
    const val SETTINGS_SUPERVISION_SAVE = "settings-supervision-save"
    const val SETTINGS_SUPERVISION_ERROR = "settings-supervision-error"
    const val SETTINGS_SUPERVISION_MIDDAY_TOGGLE = "settings-supervision-midday-toggle"
    const val SETTINGS_SUPERVISION_MORNING_START = "settings-supervision-morning-start"
    const val SETTINGS_SUPERVISION_MORNING_END = "settings-supervision-morning-end"
    const val SETTINGS_SUPERVISION_MIDDAY_START = "settings-supervision-midday-start"
    const val SETTINGS_SUPERVISION_MIDDAY_END = "settings-supervision-midday-end"
    const val SETTINGS_SUPERVISION_EVENING_START = "settings-supervision-evening-start"
    const val SETTINGS_SUPERVISION_EVENING_END = "settings-supervision-evening-end"
    const val SETTINGS_SUPERVISION_QUIET_START = "settings-supervision-quiet-start"
    const val SETTINGS_SUPERVISION_QUIET_END = "settings-supervision-quiet-end"
    const val SETTINGS_MEMORY_EMPTY = "settings-memory-empty"
    const val SETTINGS_MEMORY_CLEAR = "settings-memory-clear"
    const val SETTINGS_MEMORY_CLEAR_CONFIRM = "settings-memory-clear-confirm"
    const val SETTINGS_MEMORY_ERROR = "settings-memory-error"
    const val SETTINGS_MEMORY_EDIT_DIALOG = "settings-memory-edit-dialog"
    const val SETTINGS_MEMORY_EDIT_CONTENT = "settings-memory-edit-content"
    const val SETTINGS_MEMORY_EDIT_SAVE = "settings-memory-edit-save"
    const val SETTINGS_MEMORY_EDIT_ERROR = "settings-memory-edit-error"

    fun settingsMemoryRowTag(id: Long): String = "settings-memory-row-$id"
    fun settingsMemoryEditTag(id: Long): String = "settings-memory-edit-$id"
    fun settingsMemoryDeleteTag(id: Long): String = "settings-memory-delete-$id"
    fun settingsMemoryCategoryTag(
        category: io.github.surang.mentorloop.domain.model.MemoryCategory,
    ): String = "settings-memory-category-${category.wireName}"

    fun supervisionCountTag(count: Int): String = "settings-supervision-count-$count"

    fun permissionNotificationsRequestTag(prefix: String): String =
        "$prefix-permission-notifications-request"

    fun permissionNotificationsSettingsTag(prefix: String): String =
        "$prefix-permission-notifications-settings"

    fun permissionNotificationsRecheckTag(prefix: String): String =
        "$prefix-permission-notifications-recheck"

    fun permissionExactRequestTag(prefix: String): String =
        "$prefix-permission-exact-request"

    fun permissionExactRecheckTag(prefix: String): String =
        "$prefix-permission-exact-recheck"

    fun permissionBatteryRequestTag(prefix: String): String =
        "$prefix-permission-battery-request"

    fun permissionBatteryRecheckTag(prefix: String): String =
        "$prefix-permission-battery-recheck"

    fun permissionOemGuideTag(prefix: String): String =
        "$prefix-permission-oem-guide"

    const val ONBOARDING_SCREEN = "onboarding-screen"
    const val ONBOARDING_SKIP = "onboarding-skip"
    const val ONBOARDING_NEXT = "onboarding-next"
    const val ONBOARDING_BACK = "onboarding-back"
    const val ONBOARDING_FINISH = "onboarding-finish"
}
