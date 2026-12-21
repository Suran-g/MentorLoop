# MentorLoop MVP — Specification

- Status: Approved (local) — stored locally at the user's request; not published to GitHub
- Date: 2026-12-16
- Issue tracker: GitHub is configured for this repo, but this spec is intentionally kept local for now
- Triage label: not applied (local spec; triage vocabulary is not configured)

## Problem Statement

Self-directed learners often stall not because they lack a plan, but because nobody checks in, notices whether the work actually happened, and adjusts the plan when life gets in the way. Generic habit trackers send mechanical reminders at fixed times. General-purpose AI chat apps wait to be asked, forget context between sessions, and do not know the learner's goals, todos, or daily obligations.

Learners want the feeling of a personal mentor who knows their preferred style, checks in at natural times, reads real study output such as notes, screenshots, and photos, and holds them to their commitments. They also want to keep control of their data and their model account: no new account, no subscription, no backend holding their conversations, and no lock-in to a single AI provider.

## Solution

MentorLoop is a local-first Android app that turns the learner's own OpenAI-compatible model key, with DeepSeek as the default, into a personal AI mentor. The learner configures a mentor persona, goals, and todos. MentorLoop generates a daily supervision plan with one to three check-ins inside user-defined time windows, picks a random minute within each window, and delivers proactive mentor messages through local notifications and in-app chat.

The mentor reads the learner's goals, todos, structured memory, rolling conversation summary, recent messages, and learning outcomes (text or images such as screenshots and notes), gives feedback, and proposes goal or todo changes that the learner explicitly confirms. Everything except model requests stays on the device: no accounts, no backend, no analytics. Chat history, goals, memories, images, and plans are stored locally; the API key is encrypted; and data can be exported and imported as JSON.

## User Stories

### Onboarding, API configuration, and permissions

1. As a first-time learner, I want a short explanation of what MentorLoop does and that the mentor is an AI, so that I understand what I am installing before I share anything.
2. As a privacy-conscious learner, I want to see that my chat text and images are sent to my chosen model provider before I start, so that I can decide whether my content is safe to share.
3. As a learner with a DeepSeek key, I want DeepSeek pre-selected as the provider with the correct base URL and default model, so that I only need to paste my API key.
4. As a learner with a different OpenAI-compatible provider, I want to edit the base URL and model name, so that I can use my preferred provider.
5. As a learner, I want to paste my API key into a masked field, so that it is not visible on screen while I configure it.
6. As a learner, I want a "test connection" action that returns success or a specific error, so that I know whether my configuration works before I start chatting.
7. As a learner, I want clear messages for an invalid key, invalid model, rate limit, insufficient balance, and network failure, so that I can fix the problem without guessing.
8. As a learner, I want my API key stored encrypted on the device and excluded from logs and exports, so that a stolen export or log cannot expose it.
9. As a learner, I want to change my provider, key, or model later in settings, so that I can switch models or rotate keys.
10. As a learner, I want to skip optional permissions during onboarding, so that I can use chat and goals even if I do not want notifications or background access yet.
11. As a learner, I want plain-language explanations before notification, exact-alarm, and battery-optimization prompts, so that I understand why each permission is needed.
12. As a learner on a Xiaomi, Huawei, OPPO, or vivo device, I want a help page explaining background autostart and battery settings, so that proactive messages are not silently blocked.
13. As a learner, I want to re-open permission and background guidance later, so that I can fix reminders after changing phones or settings.

### Mentor persona

14. As a learner, I want to choose from built-in mentor presets (Strict Coach, Gentle Senior, Humorous Buddy), so that I can start quickly.
15. As a learner, I want to copy a preset and customize it, so that I can keep a known starting point without being stuck with it.
16. As a learner, I want to create a mentor persona from scratch, so that I can fully design my mentor.
17. As a learner, I want to edit structured persona fields — name, relationship, personality, strictness (1–5), speaking style, catchphrases, and banned words — so that the mentor's tone matches what I want.
18. As a learner, I want to add sample messages in my mentor's voice, so that the model can imitate the rhythm and phrasing more closely.
19. As a learner, I want to preview the system prompt assembled from my persona, so that I understand how my settings translate into instructions.
20. As an advanced learner, I want an advanced mode where I can edit the raw prompt, so that I can fine-tune behavior beyond the structured fields.
21. As a learner, I want the prompt to contain no hard-coded rule about admitting or denying being an AI; instead I want an optional identity-note field I control, so that I decide how the mentor introduces itself.
22. As a learner, I want sensible default safety boundaries in the persona (no shaming, no anxiety-inducing pressure, no medical or legal advice), and I want to be able to adjust them in advanced mode, so that the mentor stays useful without being harmful.
23. As a learner, I want to switch or edit my mentor persona later without losing chats, goals, todos, or memory, so that changing my mind does not cost my history.

### Chat and learning outcomes

24. As a learner, I want to send a text message to my mentor and receive a streaming reply, so that the conversation feels responsive.
25. As a learner, I want to see a clear "thinking" or "typing" indicator while the mentor responds, so that I know the request is in progress.
26. As a learner, I want to cancel a response while it is streaming, so that I can stop a bad or irrelevant answer.
27. As a learner, I want to retry a failed or unsatisfying response, so that transient errors do not force me to retype.
28. As a learner, I want my chat history to survive app restarts, so that I can continue where I left off.
29. As a learner, I want one continuous mentor conversation, so that the mentor has a consistent relationship with me.
30. As a learner, I want markdown and code blocks to render properly, so that study notes and code explanations are readable.
31. As a learner, I want to copy a message's text, so that I can reuse feedback or notes elsewhere.
32. As a learner, I want to delete a single message with confirmation, so that I can remove mistakes or sensitive content.
33. As a learner, I want to see timestamps on messages, so that I can understand when a check-in or reply happened.
34. As a learner, I want friendly, actionable errors when the model returns 401, 402, 429, or 5xx, or when the phone is offline, so that I know whether to fix my key, wait, or reconnect.
35. As a learner, I want the mentor's replies to reference my actual goals, todos, and recent progress, so that the advice feels personal rather than generic.
36. As a learner, I want to send a text description of what I studied and get specific feedback and follow-up questions, so that I feel accountable for the work.
37. As a learner, I want to attach a screenshot or photo to a message with an optional caption, so that the mentor can read my actual study output.
38. As a learner, I want the app to compress images before uploading, so that sending a photo is fast and does not waste tokens or data.
39. As a learner, I want to tap an image in the chat to view it full-screen, so that I can check details.
40. As a learner, I want deleting a message with an image to delete the local image file too, so that removed content does not linger on my phone.
41. As a learner, I want proactive mentor messages to appear in the same conversation as normal replies, so that the relationship feels like one continuous chat.
42. As a learner, I want tapping a proactive notification to open the chat at the relevant message, so that I can respond immediately.
43. As a learner, I want to read my history, goals, and todos while offline and see a clear offline state for AI actions, so that the app is still useful without a connection.
44. As a learner, I want the mentor to acknowledge the content of an image (text, chart, handwritten notes) and respond in context, so that visual study evidence is as useful as text.

### Goals and todos

45. As a learner, I want to create a goal with a title, notes, category, deadline, priority, and status, so that I can track what I am working toward.
46. As a learner, I want to edit a goal's details, so that I can adjust when my plan changes.
47. As a learner, I want to archive or delete a goal with confirmation, so that finished or abandoned goals do not clutter my list.
48. As a learner, I want to create a goal from an "Exam Prep" template with exam date, subjects, daily study minutes, and a weekly mock test, so that I can set up exam preparation in a few taps.
49. As a learner, I want to create a goal from a "Daily Self-Study" template with daily reading or practice and a streak, so that I can start a simple daily habit.
50. As a learner, I want to start from a blank goal, so that I am not forced into a template.
51. As a learner, I want a goal detail view that shows its todos and completion progress, so that I can see how the goal is going.
52. As a learner, I want to create a todo linked to a goal with a due date, recurrence (none, daily, weekly, or custom), and estimated minutes, so that I can break goals into concrete actions.
53. As a learner, I want to edit, complete, and delete todos, so that my list stays accurate.
54. As a learner, I want a recurring todo to generate its next occurrence when completed, so that daily and weekly habits keep moving without re-entry.
55. As a learner, I want a Today view of today's and overdue todos, so that I know what to do now.
56. As a learner, I want a simple completion rate for goals and today, so that I can see progress without complex analytics.
57. As a learner, I want the mentor to read all of my goals and todos when responding, so that it can ask about the right thing.
58. As a learner, I want the mentor to propose creating or updating a goal or todo in chat and to require my confirmation before anything is saved, so that the AI cannot silently change my plan.
59. As a learner, I want to accept or reject each AI proposal from a clear confirmation card, so that I stay in control.
60. As a learner, I want the mentor to ask for confirmation before marking a todo complete, so that it does not assume work I did not do.
61. As a learner, I want pending AI proposals to survive an app restart, so that I can decide later without losing the suggestion.

### Supervision plan and proactive messaging

62. As a learner, I want the mentor to generate a daily supervision plan with one to three check-ins, each with a time window, intent (plan, progress, review), and personalized draft, so that my day has a mentor-shaped rhythm.
63. As a learner, I want to see today's supervision plan on the Today screen with each check-in's window, intent, and status, so that I know what the mentor plans to do.
64. As a learner, I want to edit the plan's times or intents manually, so that I can fit it around my day.
65. As a learner, I want to tell the mentor in chat that my schedule changed and have it adjust the plan within my allowed windows and daily count, with a visible "plan updated" card and an undo action, so that the plan stays realistic.
66. As a learner, I want each check-in to land at a random minute inside its window rather than always at the same clock time, so that it feels less mechanical.
67. As a learner, I want the default rhythm of two check-ins per day (morning 07:30–09:30 and evening 20:30–22:30), so that I get support without being overwhelmed.
68. As a learner, I want to change the number of check-ins between one and three per day, so that I can tune the pressure.
69. As a learner, I want to change the time windows and quiet hours, so that the mentor respects my schedule.
70. As a learner, I want no proactive messages during my quiet hours (default 23:00–07:30), so that the app never wakes me.
71. As a learner, I want the mentor to skip a check-in when the related todo is already completed, so that it does not nag me about finished work.
72. As a learner, I want the mentor to delay a check-in if I am actively chatting, so that it does not interrupt an ongoing conversation.
73. As a learner, I want the check-in content refreshed with my latest context at send time when I am online, so that the message reflects what I actually did today.
74. As a learner, I want a pre-generated draft sent when I am offline or the model call fails, so that proactive support still works without a connection.
75. As a learner, I want at most one follow-up if I do not respond for two hours, so that the mentor is persistent but not spammy.
76. As a learner, I want a hard daily cap of three check-ins plus one follow-up, so that no bug or model decision can flood me.
77. As a learner, I want to pause and resume supervision at any time, so that I can take breaks without losing my plan.
78. As a learner, I want a local notification for each proactive message, and tapping it opens the chat at that message, so that I can respond from the lock screen or notification shade.
79. As a learner, I want proactive messages to be generated and stored in chat even if notification permission is denied, so that I still see them when I open the app.
80. As a learner, I want the app to fall back to inexact scheduling and explain the trade-off if exact-alarm permission is denied, so that reminders still work approximately.
81. As a learner, I want the next day's plan generated the night before or on first open, with a minimal fallback plan if it is missing in the morning, so that a killed app or an offline night does not break the daily rhythm.
82. As a learner, I want check-in statuses (planned, sent, skipped, delayed) recorded, so that I can understand what happened.
83. As a learner, I want the Today screen and chat to stay consistent when a plan is adjusted, skipped, or undone, so that I am not confused about what the mentor will do.

### Memory and context

84. As a learner, I want the mentor to save structured facts I share (exam date, subjects, weak areas, preferences, commitments), so that it remembers what matters across sessions.
85. As a learner, I want to view, edit, and delete saved memory items in settings, so that I control what the mentor remembers.
86. As a learner, I want a rolling summary of long conversations, so that important context is not lost when old messages are trimmed.
87. As a learner, I want each AI reply to include my persona, current goals and todos, recent messages, summary, and memory, so that responses stay coherent.
88. As a learner, I want to clear all mentor memory separately from chat history, so that I can reset what it knows about me without deleting my conversation.
89. As a learner, I want memory items included in JSON export, so that my backup preserves what the mentor knows.
90. As a learner, I want the mentor to keep important facts through long chats without a vector database, so that the app stays lightweight and private.

### Data, privacy, and backup

91. As a privacy-conscious learner, I want all chat, goals, todos, plans, memory, and images stored locally on my device, so that no MentorLoop server holds my data.
92. As a privacy-conscious learner, I want no analytics or telemetry, so that my usage is not tracked.
93. As a learner, I want to export my data to a versioned JSON file containing chat text, goals, todos, persona, memory, and plans, so that I can back up or move my data.
94. As a learner, I want exports to exclude my API key and image files, so that a shared backup does not leak my key or bloat the file.
95. As a learner, I want a clear warning that exported JSON is plaintext, so that I can store it safely.
96. As a learner, I want to import a MentorLoop export with a replace-all confirmation, so that restoring a backup is predictable.
97. As a learner, I want import validation to report schema or version errors clearly, so that a corrupt or incompatible file does not silently wipe my data.
98. As a learner, I want to clear all app data from settings with a confirmation, so that I can reset the app completely.
99. As a learner, I want the privacy disclosure (chat and images sent to my model provider) available again in settings, so that I can check it later.
100. As a learner, I want the app not to auto-delete my chat or images, so that nothing disappears without my action.
101. As a learner, I want deleting a single message to be confirmed and reflected in exports, so that my backup matches what I deleted.

### Visual, UX, and accessibility

102. As a learner, I want a minimal, efficient interface with a clear hierarchy, so that I can focus on studying rather than navigating the app.
103. As a learner, I want light and dark themes that follow the system or can be chosen manually, so that the app is comfortable in different environments.
104. As a learner, I want Today, Chat, Goals, and Settings reachable from a bottom navigation bar, so that the main areas are always one tap away.
105. As a learner, I want clear loading, empty, and error states on every screen, so that I always know what is happening.
106. As a learner, I want accessible text scaling and contrast, so that the app remains usable with system font-size and accessibility settings.
107. As a learner, I want the app to show "MentorLoop" with the Chinese subtitle "你的 AI 导师", so that the app's identity is clear.
108. As a learner, I want the layout to work on common phone sizes without clipping, so that I can use it on my device.
109. As a learner, I want a chat-first experience with the Today plan card as the daily entry point, so that the mentor relationship is central.

### Build, distribution, and documentation

110. As a maintainer, I want to build a debug APK locally with one documented command, so that I can install and test the app without CI.
111. As a maintainer, I want a README covering setup, API key configuration, build and install steps, privacy notes, and known limitations, so that another user can run the app.
112. As a maintainer, I want the project licensed under MIT, so that the code can be shared and reused.
113. As a maintainer, I want the repository to stay private and CI-free for now, so that distribution is limited to APK sharing while the app matures.
114. As a maintainer, I want consistent versioning starting at 0.1.0, so that debug builds can be identified.
115. As a maintainer, I want the architecture to allow a future public repo and CI release path without rewriting the app, so that distribution can expand later.

## Implementation Decisions

### Product constraints

- Android-only, single-user per install, local-first, phone-first.
- UI language is Chinese; code, identifiers, and documentation are English.
- Bring-your-own-key (BYOK): the learner configures an OpenAI-compatible provider; DeepSeek is the default preset.
- No accounts, no backend, no cloud sync, no FCM, no Play Store, no CI in the MVP.
- Repository is private for now, licensed MIT; distribution is a locally built debug APK.
- Package identity `io.github.surang.mentorloop`; app display name `MentorLoop` with Chinese subtitle `你的 AI 导师`; version starts at `0.1.0`.
- minSdk 26 (Android 8.0), targetSdk 36.
- No analytics or telemetry.

### Architecture

- Single Android app module, organized into UI, domain/application, data, platform, and AI gateway layers.
- UI: Jetpack Compose, Material 3, Navigation Compose, one Activity, ViewModels exposing immutable state.
- Domain/application: prompt assembly, context assembly, supervision engine, tool handling, templates, export/import, memory rules.
- Data: Room for persisted entities, DataStore for settings, Android Keystore-backed encrypted storage for the API key, app-private storage for images.
- Platform: alarm and WorkManager scheduling, notifications, boot/time-change rescheduling, permission coordination.
- AI gateway: OpenAI-compatible Chat Completions client using OkHttp with SSE streaming and function calling; model-specific parameters (such as DeepSeek thinking mode) are isolated here.
- Manual dependency injection through an application container; no Hilt.
- Coroutines and Flow throughout; no blocking work on the main thread.
- Single continuous mentor conversation; no conversation list in MVP.
- The `frontend-design` skill must be loaded before M0 UI work begins, and its principles adapted to Compose and Material 3.

### Domain model

| Entity | Key fields and behavior |
|---|---|
| MentorProfile | Name, relationship, personality, strictness (1–5), speaking style, catchphrases, banned words, sample messages, optional identity note, optional raw prompt override, safety boundaries, preset origin, timestamps. A single active profile in MVP; presets can be copied. |
| Goal | Title, description, category, deadline, priority (low/medium/high), status (active/completed/archived), template origin, timestamps. |
| Todo | Optional goal link, title, notes, due time, recurrence rule (none/daily/weekly/custom), estimated minutes, status (open/completed), completion time, timestamps. Completing a recurring todo creates the next occurrence. |
| Message | Role (user/mentor/system), kind (text, image, confirmation card, plan update, notice), content, image references, status (sending/streaming/sent/failed/cancelled), proactive flag, timestamp, optional token usage, optional tool-call reference. |
| PendingAction | Linked message, tool name, validated arguments, status (pending/confirmed/rejected/applied/failed), timestamps, error detail. Persisted so confirmation cards survive restart. |
| SupervisionPlan | Local date, generated time, source (AI or fallback), status, list of check-ins. |
| SupervisionCheckin | Plan link, local time window (start/end), intent (plan/progress/review/follow-up), draft text, status (planned/scheduled/sent/skipped/delayed/cancelled), scheduled time, sent message link, skip reason, timestamps. |
| MemoryFact | Category (exam date, subject, weakness, preference, commitment, other), content, optional source message, timestamps. |
| ConversationSummary | Rolling summary text, last covered message, updated time. |
| AppSettings | Provider base URL and model name, generation settings, supervision count/windows/quiet hours, notification toggle, theme, onboarding state. API key is not stored here. |
| ImageAttachment | App-private file reference, MIME type, dimensions, size, created time. |
| ExportDocument | Schema version, export time, app version, and exported entities. API key and image binaries are excluded. |

### Mentor profile and prompt assembly

- Built-in presets: Strict Coach, Gentle Senior, Humorous Buddy. Each can be copied and edited.
- Structured fields are the primary editing surface. The app composes a persona block from them.
- Sample messages are optional and are included as style examples.
- An advanced mode allows editing a raw prompt override. When present, the override replaces the generated persona block; structured values are preserved in the UI.
- The identity note is optional and empty by default. No rule requiring the model to admit or deny being an AI is hard-coded in the system prompt; the app-level onboarding disclosure remains separate and is always shown.
- Default safety boundaries (no shaming, no anxiety-inducing pressure, no medical or legal advice) are part of the composed persona and can be adjusted in advanced mode.
- Prompt layers, in order: base behavior and tool instructions, persona block, current date/time and timezone, goals/todos snapshot, memory facts and rolling summary, recent conversation messages.
- The prompt instructs the mentor to reply in Chinese by default, stay concise, reference concrete goals/todos when relevant, use tools for writes, and never invent schedule or progress facts.
- A prompt preview screen shows the assembled system prompt for the current profile and context.

### AI gateway and model behavior

- OpenAI-compatible Chat Completions API over HTTPS.
- Default preset: DeepSeek, base URL `https://api.deepseek.com`, model `deepseek-flash`.
- Other presets: OpenAI, Qwen/DashScope-compatible, and Custom. Base URL and model name are always editable; no hard-coded model list restricts the user.
- Test connection performs a minimal request and reports success, HTTP status/message categories, or network failure without exposing the key.
- Chat uses SSE streaming. The client parses content deltas and tool-call deltas, supports cancellation, and surfaces stream end and errors distinctly.
- Vision: images are sent as base64 data URLs in user messages only. Images are compressed locally to a JPEG of roughly 1300 px on the long edge at about 85% quality; supported input formats for the provider are JPEG, PNG, GIF, and WebP. Oversized or unsupported files are rejected with a clear message.
- Tool calling uses OpenAI-compatible function calling. Tool argument schemas are validated locally; invalid arguments produce a failed tool result rather than a write.
- Thinking mode: disabled for normal chat for latency; enabled for daily plan generation when the active provider supports it (DeepSeek preset). The gateway tolerates providers that do not support this parameter.
- Context trimming is token-aware: system prompt, goals/todos snapshot, memory, and summary are always retained; oldest conversation messages are trimmed first. Images are included only for recent messages within a small budget; older image content is represented through text and summary.
- Rolling summaries are generated after a message threshold or when the app detects a natural break; summary failures never block chat.
- Errors are mapped to actionable user messages for 401 (key), 402/insufficient balance, 429 (rate limit), 5xx (provider), timeout, and offline. The API key is redacted from all logs and error text.
- Token usage returned by the provider is stored with assistant messages; no cost dashboard is included in MVP.

### AI tool contract

- Read-only context (goals, todos, memory, summary, recent messages) is injected into the prompt; no separate read tools are required.
- Mutating tools that require explicit user confirmation:
  - `create_goal(title, description, category, deadline, priority)`.
  - `update_goal(goalId, changed fields)`.
  - `archive_goal(goalId)`.
  - `create_todo(goalId, title, notes, dueAt, recurrence, estimatedMinutes)`.
  - `update_todo(todoId, changed fields)`.
  - `complete_todo(todoId)`.
- Each mutating tool call creates a pending action and a confirmation card showing a human-readable summary or diff. Accepting applies the change in a transaction; rejecting leaves data untouched. No goal or todo write happens without confirmation.
- `update_supervision_plan(changes)` adjusts check-in windows, intents, or drafts within the user's configured windows, daily count, and quiet hours. It is applied automatically within bounds, shows a plan-update card in chat, and offers undo. Out-of-bounds requests are rejected and explained.
- `save_memory(facts)` upserts structured facts by category/content, is applied automatically, and is visible and editable in the memory settings screen.
- Confirmation results are recorded in the conversation and included in future context so the mentor knows what was applied or rejected.
- Pending actions persist across app restarts.

### Context and memory

- Single mentor conversation.
- The mentor's context consists of the assembled system prompt, a rolling summary, structured memory facts, the current goals/todos snapshot, and the recent message window.
- Memory facts are saved only through the `save_memory` tool; the user can view, edit, and delete them in settings.
- Memory can be cleared independently of chat history.
- No vector database or retrieval-augmented generation in MVP.
- Summaries are stored separately and associated with the last covered message to avoid double-summarizing.

### Supervision plan and scheduling

- A daily supervision plan is generated for the next local day at approximately 22:00, or on first app open if no plan exists for the current day.
- If a plan is missing in the morning (for example, the app was force-stopped or offline overnight), a minimal fallback plan is generated from templates.
- A plan contains one to three check-ins. Each check-in has a time window, an intent (plan, progress, review, or follow-up), a personalized draft, and a status.
- Default schedule: two check-ins per day, morning window 07:30–09:30 and evening window 20:30–22:30. An optional midday window 12:30–14:00 is available and off by default.
- Default quiet hours: 23:00–07:30.
- Users can change the daily count (1–3), windows, and quiet hours. Validation requires non-overlapping windows of at least 10 minutes, within the same local day, and no planned delivery inside quiet hours.
- Each check-in is scheduled at a uniformly random minute inside its window. Scheduled times are persisted; rescheduling uses a new random minute.
- Delivery decision at the scheduled time:
  - Do not send during quiet hours or when supervision is paused.
  - Skip if the plan/check-in is cancelled or if the explicitly linked todo is already completed.
  - Delay if the learner is actively chatting; re-evaluate within 30 minutes or before the window closes.
  - If online, refresh the message with the latest context using the model; if offline, rate-limited, or the request fails within a short timeout, send the stored draft.
  - Persist the mentor message with the proactive flag, mark the check-in sent, and notify if notification permission is granted.
  - If notification permission is denied, still persist the message in chat without an OS notification.
- Follow-up: if the learner has not replied or been active for two hours after a proactive message, at most one follow-up check-in may be added within the daily budget and outside quiet hours.
- Hard daily cap: three check-ins plus one follow-up. The engine refuses to create or send beyond the cap.
- Pausing supervision suppresses plan generation and delivery until resumed; the current plan remains visible.
- Plan generation and summaries use WorkManager; check-in delivery uses AlarmManager exact alarms where permitted.
- If exact-alarm permission is unavailable, the app falls back to inexact scheduling (WorkManager/inexact alarm) and explains the reduced reliability.
- Alarms and work are rescheduled after device reboot, timezone changes, and clock changes; stale or past-due check-ins are re-evaluated rather than sent late outside their window.
- The app documents the local-first reliability limitation: force-stopping the app or aggressive OEM battery management may delay or suppress reminders; no backend or FCM guarantee exists in MVP.

### Notifications and permissions

- One notification channel for mentor check-ins with a clear Chinese label.
- Tapping a notification opens the app at the relevant chat message, including from a cold start.
- No quick-reply or action buttons in MVP.
- Permission coordination covers notification permission (Android 13+), exact-alarm special access (Android 12+), optional battery-optimization exemption, and OEM autostart/battery guidance.
- Every permission prompt is preceded by an explanation of why it is needed and what degrades if it is denied.
- Denying optional permissions never blocks chat, goals, or local history.

### Goals, todos, and templates

- Goal fields: title, description, category, deadline, priority, status.
- Todo fields: optional goal link, title, notes, due time, recurrence, estimated minutes, status.
- Recurrence supports none, daily, weekly, and custom intervals. Completing a recurring todo creates the next occurrence relative to the completion or due date according to the rule.
- Exam Prep template: creates a goal with exam date, subject list, daily study minutes, and a weekly mock-test todo; generates daily subject study todos and a weekly mock-test todo.
- Daily Self-Study template: creates a goal with a daily reading/practice todo and tracks a simple streak from completed days.
- Templates are starting points: instantiated goals and todos are ordinary editable records.
- Today view shows todos due today and overdue open todos. Goal detail shows linked todos and completion rate.
- Completion rate is a simple completed/total ratio for a goal and for today; no charts or trend analytics in MVP.
- AI reads all goals and todos; writes require confirmation as described in the tool contract.

### Images and learning outcomes

- Image input comes from the system photo picker or camera.
- The app stores a compressed copy in app-private storage and shows a thumbnail in chat; tapping opens a full-screen viewer.
- Sending an image includes its base64 data URL and optional text caption in the user message.
- Deleting a message deletes its local image if no other record references it.
- Images are excluded from JSON export; exported messages retain a textual placeholder for omitted images.
- Future document and third-party context sources are planned behind `AttachmentSource` and `ContextSource` interfaces; no implementation is included in MVP.

### Data storage, privacy, and export/import

- All app data is stored locally: Room for structured data, DataStore for settings, app-private files for images, Keystore-backed encrypted storage for the API key.
- API key never appears in Room, logs, exports, or crash messages.
- Onboarding displays a clear disclosure that chat text and images are sent to the configured model provider. The same disclosure is available in settings.
- Export produces a versioned plaintext JSON document containing mentor profile, goals, todos, messages (text plus omitted-image markers), supervision plans, memory facts, conversation summary, and settings excluding the API key. Image binaries are not included.
- Export UI warns that the file is plaintext and is the user's responsibility to store.
- Import validates schema version and structure, displays a summary of incoming data, and requires explicit confirmation before replacing all existing data. Import runs transactionally and rolls back on failure. Newer unsupported schema versions are rejected with a clear message.
- Clear-all-data removes Room data, DataStore settings, images, and the encrypted API key after confirmation.
- Deleting a message requires confirmation and updates related references; exports reflect the deletion.
- No automatic deletion or retention expiry in MVP.
- Reference behavior: `MentorProfile` is not hard-coded as a real person; the app-level disclosure identifies the mentor as AI, while the prompt-level identity note remains user-controlled.

### Visual design and navigation

- Visual direction: minimal efficiency, calm and dense but legible; light and dark themes, following the system or chosen manually.
- Material 3 with a small set of design tokens (color roles, typography scale, spacing, radii, elevation); one restrained accent color.
- Bottom navigation: Today, Chat, Goals, Settings. Onboarding is a separate flow before the main shell.
- Today: date, greeting, supervision plan card with editable check-ins, today's and overdue todos, simple progress, quick entry to chat.
- Chat: single conversation, streaming bubbles, image attachments, confirmation cards, plan-update cards, retry/cancel states, empty and error states.
- Goals: goal list, goal detail with todos and progress, templates, create/edit flows.
- Settings: provider and model, persona editor and prompt preview, supervision schedule and quiet hours, notification and background permission guidance, memory management, export/import, clear data, privacy disclosure, about.
- Loading, empty, and error states are explicit on every screen; accessibility supports system font scaling and sufficient contrast.
- M0 delivers the four core screens plus onboarding shell with fake data and both themes, before real API and persistence wiring.

### Extension points

- `AttachmentSource` and `ContextSource` interfaces are reserved for future documents and third-party connections; no implementations in MVP.
- The AI gateway is provider-agnostic behind the OpenAI-compatible contract so a different provider or model can be configured without UI changes.
- The repository can later become public and gain CI release builds without changing app architecture.

### Delivery milestones

| Milestone | Deliverable | Acceptance |
|---|---|---|
| M0 | Design system and four-screen UI shell with fake data, onboarding shell, light/dark themes | Clickable prototype; no API or database required; visual direction approved |
| M1 | Onboarding, API configuration and connection test, persona editor, streaming chat, local persistence | DeepSeek key tests successfully; streaming replies work; history survives restart; errors are actionable |
| M2 | Goals, todos, templates, today view, AI tool proposals and confirmation cards | AI can read context and propose changes; only confirmed changes persist; pending proposals survive restart |
| M3 | Daily supervision plan, random-window scheduling, alarms/notifications, permission flows, offline fallback | Notification arrives within window; tap opens the right message; quiet hours respected; offline draft works |
| M4 | Image input with DeepSeek vision, memory and summary, JSON export/import | Image feedback works; memory is editable; export/import round-trips and rejects invalid files |
| M5 | Visual polish, empty/error states, accessibility pass, README, local debug APK | Core flows pass on emulator and a physical device; APK installs and runs |

## Testing Decisions

### Test seams

- Confirmed primary seam: the application container plus the root app composable. Behavioral tests construct the app with a test container that supplies an in-memory Room database, fake clock and random source, fake reminder scheduler, fake notifier, fake permission state, and a MockWebServer acting as the OpenAI-compatible provider. Tests drive user-visible flows through Compose UI semantics and advance time through the injected clock and scheduler.
- Pure domain functions (window randomizer, plan validator, context trimmer, SSE and tool-call parser, export serializer) are tested directly with deterministic inputs. They perform no I/O and do not add integration seams.
- No additional integration seams are planned for MVP; the ideal is one seam at the highest practical point.

### What makes a good test

- Tests assert external, user-visible behavior and public outcomes, not private implementation details or exact prompt wording.
- Tests are deterministic: no real network, no real wall-clock waiting, no real alarms, no dependence on a live DeepSeek key.
- Prompt-related tests capture the request sent to the fake provider and assert structural facts (for example, that persona, goals, memory, and summary are present and that no hard-coded identity rule exists), not full prose snapshots.
- Tests are independent and fast enough to run frequently; each test sets up its own state.
- Tool and confirmation tests assert that no write occurs without confirmation and that persistence matches the confirmed action.

### Modules and behaviors to test

- Onboarding and API configuration: validation, test-connection success and error mapping, key masking, optional-permission skip, settings changes.
- Persona and prompt assembly: preset copy/edit, structured field composition, sample messages, advanced override, optional identity note, safety defaults, prompt preview.
- Chat: streaming assembly, cancel, retry, persistence, error mapping, single-conversation behavior.
- Context and memory: trimming, summary inclusion, `save_memory` upsert, memory edit/delete/clear, inclusion in export.
- Tools and confirmations: pending-action creation, accept/reject, transactional apply, invalid argument rejection, persistence across restart, plan adjustment bounds and undo.
- Goals and todos: CRUD, archive/delete confirmation, recurrence generation, Today view, completion rate, template instantiation.
- Supervision engine: random minute inside windows, quiet hours, daily count bounds, quiet-hour suppression, skip when linked todo is complete, delay while chatting, send-time refresh versus offline draft, one follow-up after two hours, hard daily cap, pause/resume, nightly generation and morning fallback, check-in status transitions, reschedule after reboot/timezone change.
- Notifications and permissions: notification content, tap-to-chat deep link, notification-denied behavior, exact-alarm-denied fallback messaging.
- Images: compression target, request shape with base64 data URL, unsupported/oversize rejection, deletion cascade.
- Export/import: round-trip fidelity, exclusion of API key and images, plaintext warning state, schema version validation, replace-all confirmation, rollback on failure, delete reflected in export.
- Persistence: Room entities and relationships, DataStore defaults, pending actions, plan/check-in scheduling state.

### Test tooling and prior art

- There is no existing test code or prior art in this greenfield repository; these tests establish the conventions.
- Tooling: JUnit, kotlinx-coroutines-test, Turbine for flows, Compose UI Test, MockWebServer for the OpenAI-compatible boundary, in-memory Room, and lightweight fakes for clock, random, scheduler, notifier, and permissions.
- Manual acceptance is required for real DeepSeek connectivity, real device notifications and exact-alarm behavior, OEM battery settings, camera/gallery flows, and visual review in light and dark themes. The emulator covers UI and logic; a physical device covers notifications and image capture.

## Out of Scope

- User accounts, authentication, cloud sync, backend services, and FCM push.
- Play Store distribution, CI pipelines, automated releases, and in-app updates.
- iOS or other platforms.
- Voice input, voice output, and speech transcription.
- Document parsing (PDF, Word, notes), DeepSeek Files API integration, and third-party connectors such as Notion, Obsidian, calendars, or learning apps. Interfaces are reserved only.
- Complex analytics, charts, trends beyond simple completion rate and streak.
- Notification quick reply and notification action buttons.
- Multiple conversation threads.
- Vector databases, embeddings, and retrieval-augmented generation.
- Automatic deletion or retention expiry of chat and images.
- Monetization, subscriptions, or multi-user support.
- Tablet and foldable-specific layouts.
- Guaranteed exact delivery when the app is force-stopped or under aggressive OEM battery management.
- Identity verification or impersonation of a real person.

## Further Notes

### Domain vocabulary

- **Learner**: the single user of the app on a device.
- **Mentor**: the AI persona configured by the learner.
- **Supervision plan**: the daily set of one to three mentor check-ins with time windows, intents, and drafts.
- **Check-in**: one scheduled proactive mentor message inside the supervision plan.
- **Learning outcome**: text or image content the learner sends to show what they studied.
- **Memory fact**: a structured piece of information the mentor retains about the learner.
- **Confirmation card**: the in-chat UI that lets the learner accept or reject a proposed goal or todo change.
- **Pending action**: a persisted mutating tool call awaiting confirmation or execution.

There is no `GLOSSARY.md` or ADR set in this repository yet; this spec defines the vocabulary for MVP and may serve as input for a future glossary.

### DeepSeek API facts

- DeepSeek's OpenAI-compatible base URL is `https://api.deepseek.com`; the current default chat model `deepseek-flash` supports text, images, tool calls, and streaming, and is the model used for vision. `deepseek-v4-pro` is text-only. Model names, pricing, and capabilities can change and are user-editable.
- Vision supports JPEG, PNG, GIF, and WebP; images can be passed inline as base64 data URLs. Images in assistant messages are rejected. Images are resized by the provider to a bounded token cost per image, so local compression keeps requests small without reducing useful detail.
- DeepSeek offers a Files API and file parsing for documents; these are not used in MVP and are future extension points.

### Reliability and distribution notes

- Local scheduling is inherently best-effort: Doze, exact-alarm restrictions, and OEM battery policies may delay or suppress notifications. The app must communicate this honestly and guide the user to relevant settings.
- The GitHub repository stays private and CI-free for now; the debug APK is built locally and shared directly. A future public repository can add CI release builds and a release signing key without app changes.
- The app is not on the Play Store, so Play Store policies do not drive permission choices; permission requests still must be explained and optional.

### Process notes

- This spec is stored locally rather than published to the GitHub issue tracker, per the user's instruction. No triage label is applied.
- The user confirmed the spec, the primary test seam, and the ticket breakdown after merging tickets 05+06, 07+08, and 12+13. Tickets are stored locally under `.scratch/mentorloop-mvp/issues/`; no application code has been written yet.
- Before frontend production work starts, the `frontend-design` skill must be loaded.
- The three interpretations confirmed by the user: identity-related rules are not hard-coded in the prompt and are user-configurable; MVP export is plaintext JSON without API key or images, with replace-all import; M0 covers four key screens plus onboarding shell and design tokens, with app icon/logo decided in M0.
