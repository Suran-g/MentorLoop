# MentorLoop

[English](#english) | [简体中文](#chinese)

<a id="english"></a>

MentorLoop is a local-first Android app that turns your own OpenAI-compatible model API key — with DeepSeek as the default preset — into a personal AI mentor for self-directed learning. It keeps your goals, todos, mentor persona, memory, chat history, images, and daily supervision plans on your device, with no accounts, backend, analytics, or telemetry.

The UI is in Chinese (`MentorLoop · 你的 AI 导师`); code and identifiers are in English, and this README is available in English and 简体中文.

## Download

Prebuilt debug APKs are published on [GitHub Releases](https://github.com/Suran-g/MentorLoop/releases). MentorLoop has no CI; release assets are built locally and uploaded manually.

## Features

- **Onboarding and privacy disclosure**: explains that the mentor is AI, what is sent to your chosen model provider, and lets you skip optional permissions.
- **Bring your own key**: DeepSeek (`https://api.deepseek.com`, `deepseek-flash`) is pre-selected; OpenAI, Qwen/DashScope, and custom OpenAI-compatible providers are available, with editable base URL and model name, a masked API key field, and an actionable connection test.
- **Mentor persona editor**: built-in presets (Strict Coach, Gentle Senior, Humorous Buddy), copy/blank flows, structured fields (name, relationship, personality, strictness, speaking style, catchphrases, banned words, sample messages), optional identity note, advanced safety boundaries and raw prompt override, and a live assembled system-prompt preview.
- **Streaming chat**: one continuous mentor conversation with SSE streaming, cancel, retry, markdown/code rendering, copy/delete, timestamps, offline banner, and actionable 401/402/429/5xx/network errors.
- **Learning outcomes with images**: attach a screenshot or photo with an optional caption, view it full-screen, compress locally before upload, and delete the local image when the message is deleted.
- **Goals, todos, and templates**: goal CRUD with deadline/priority/status, Exam Prep and Daily Self-Study templates, linked todos with due dates, recurrence, estimated minutes, completion rate and streak.
- **Today view**: daily supervision plan card (editable check-in windows/intents, paused state, fallback plan) plus today's and overdue todos with quick completion.
- **AI tools with confirmation**: the mentor reads your goals, todos, and memory, can propose goal/todo changes that require explicit confirmation, and can adjust the daily supervision plan within your configured bounds with an undo card.
- **Supervision scheduling and notifications**: one to three daily check-ins inside randomized windows, quiet hours, pause/resume, offline fallback drafts, one follow-up after two hours, hard daily cap, nightly plan generation, and morning fallback. Optional notification, exact-alarm, and battery-optimization permissions each have plain-language explanations and OEM background guidance.
- **Structured memory and rolling summaries**: memory facts saved through the `save_memory` tool can be viewed, edited, deleted, or cleared independently of chat; long conversations are summarized into context without a vector database.
- **Data backup and privacy controls**: versioned plaintext JSON export (excluding the API key and image files), validated replace-all import with a summary and confirmation, clear-all-data, and a privacy disclosure that can be revisited from Settings.
- **Light and dark editorial theme**: warm paper/ink palette with a restrained vermilion accent, serif headings, clear hierarchy, and support for large system font sizes.

## Privacy and data model

MentorLoop is local-first:

- **No accounts, no backend, no cloud sync, no FCM, no analytics, and no telemetry.** Distribution is a locally built debug APK.
- **What leaves the device:** chat text and images you send to the mentor are sent to the model provider you configure (for example DeepSeek) to generate replies and understand images. MentorLoop itself has no server.
- **API key:** stored encrypted on-device through Android Keystore-backed storage. It is never written to Room, logs, error text, or JSON exports. The key input is masked and never pre-filled.
- **Local storage:**
  - **Room database (v10)** for mentor profile, goals, todos, messages, pending actions, supervision plans/check-ins, memory facts, conversation summary, and image attachment metadata.
  - **DataStore** for non-secret provider settings and supervision schedule settings.
  - **App-private storage** for compressed JPEG image copies.
  - **Android Keystore** for the encrypted API key.
- **Retention:** nothing is auto-deleted. Deleting a message with an image removes the local image file; clearing all data removes Room data, DataStore settings, images, schedules/notifications, and the encrypted API key.
- **Export/import:** export produces a versioned **plaintext** JSON document containing your persona, goals, todos, messages, pending actions, supervision plans, memory, conversation summary, and non-secret settings. Image binaries and the API key are excluded; messages with images keep a textual omitted-image placeholder. Import validates schema version/structure, shows an incoming-data summary, requires explicit confirmation, and replaces all existing data transactionally while preserving the current API key. Newer unsupported schemas are rejected without wiping data.

## Requirements

- **JDK 21** (for example `/usr/lib/jvm/java-21-openjdk-amd64`)
- **Android SDK** with platform/build tools for compileSdk 36 and an Android emulator or physical device running Android 8.0+ (API 26+; targetSdk 36)
- A configured `ANDROID_HOME` / `ANDROID_SDK_ROOT` and `local.properties` pointing to the SDK (for example `sdk.dir=/path/to/Android/Sdk`)
- The Gradle wrapper (`./gradlew`, Gradle 9.6.0) — no global Gradle install needed
- For tests: an emulator or device for `connectedDebugAndroidTest`; unit tests run on the JVM

The build uses AGP 9.5.3 with built-in Kotlin support. Do not apply the `kotlin.android` plugin.

## Configure an API key

1. Launch MentorLoop. Onboarding is reachable from **Settings → 隐私与引导 → 重新查看引导**, and provider settings are always editable under **Settings → 模型与接口**.
2. Choose a provider preset:
   - **DeepSeek (default)**: base URL `https://api.deepseek.com`, model `deepseek-flash`
   - **OpenAI**: default base URL/model preset
   - **Qwen**: DashScope-compatible preset
   - **Custom**: blank base URL/model for any other OpenAI-compatible Chat Completions endpoint
   Base URL and model name are editable for every preset.
3. Paste your API key into the masked **API Key** field.
4. Tap **测试连接** to send a minimal request. Success or a specific error (invalid key 401, insufficient balance 402, rate limit 429, 5xx, invalid model/URL, network/timeout/offline) is reported without exposing the key.
5. Tap **保存设置**. The key is encrypted in Android Keystore and the field is cleared.

The repository contains no API key. Do not commit keys or put them in project files, screenshots, logs, or backups.

## Build and install the debug APK

```bash
export ANDROID_HOME=/path/to/Android/Sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export JAVA_HOME=/path/to/jdk-21

./gradlew assembleDebug --console=plain
```

The debug APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

Install it on a connected emulator or device (package `io.github.surang.mentorloop`, version `0.1.0` / versionCode `1`):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.github.surang.mentorloop/.MainActivity
```

To start from a fresh state:

```bash
adb shell pm clear io.github.surang.mentorloop
```

## Running tests and lint

```bash
# JVM unit tests (domain, gateway parsing, export codec, copy, contrast)
./gradlew testDebugUnitTest --console=plain

# Connected Compose/Android tests (requires a running emulator or device)
./gradlew connectedDebugAndroidTest --console=plain

# Android lint
./gradlew lintDebug --console=plain

# Full verification
./gradlew testDebugUnitTest assembleDebug connectedDebugAndroidTest --console=plain
```

Connected tests use the primary test seam: `MentorLoopRoot` plus a `TestAppContainer` supplying in-memory stores, a fake clock/random source, fake reminder scheduler/notifier/permission state, and a `MockWebServer` acting as the OpenAI-compatible provider. No real network or live API key is required for the automated suite.

## Project structure and architecture

Single Android application module (`:app`), organized by layer:

```
app/src/main/java/io/github/surang/mentorloop/
├── MainActivity.kt / MentorLoopApplication.kt   # Activity, deep-link handling, app container
├── ai/                 # OpenAI-compatible gateway (OkHttp, SSE streaming, tool calls, vision, presets)
├── app/                # AppContainer interface, DefaultAppContainer (manual DI), transaction runner
├── backup/             # Versioned JSON export codec and DataBackupManager (import/clear)
├── data/               # Room database/DAO-backed stores, DataStore stores, Keystore API key store, image store
├── domain/
│   ├── model/          # MentorProfile, Goal, Todo, SupervisionPlan, MemoryFact, etc.
│   ├── prompt/         # Prompt/context assembly, token budget, trimming, image policy
│   ├── supervision/    # Supervision engine, plan generation/validation/editing, timing
│   ├── tools/          # Goal/todo/memory/plan tool schemas, validation, and services
│   ├── memory/         # Memory rules, context layer, tool service
│   ├── summary/        # Rolling summary trigger and service
│   ├── goals/          # Goal templates (Exam Prep, Daily Self-Study)
│   └── image/          # Image validation constants
├── platform/           # Alarms/WorkManager receivers & workers, notifications, permissions, image picker/processor, SAF backup gateway, clock/random/network
└── ui/
    ├── theme/          # Editorial color tokens, typography, spacing, shapes
    ├── components/     # Shared editorial UI primitives, cards, chat bubbles, state views
    ├── today/          # Today screen, supervision plan controller, check-in editor
    ├── chat/           # Single-conversation chat screen/controller
    ├── goals/          # Goals list/detail, goal & todo editors, templates
    ├── settings/       # Provider, persona, supervision, notifications, memory, data, privacy, about
    ├── onboarding/     # Five-step onboarding flow
    ├── permissions/    # Permission explanations, actions, OEM guidance
    ├── persona/        # Persona editor shared by onboarding and settings
    └── navigation/     # Top-level destinations
```

Key architectural choices:

- **UI:** Jetpack Compose, Material 3, Navigation Compose, single Activity; screens expose state via small controllers/ViewModels and immutable UI models.
- **Domain/application:** pure domain rules for prompt assembly, context trimming, supervision timing/validation, tool validation, templates, memory rules, and export/import codec.
- **Data:** Room for persisted entities (schema v10), DataStore for settings, Android Keystore for the API key, app-private files for images.
- **Platform:** `AlarmManager` exact alarms where permitted with inexact/WorkManager fallback, WorkManager for plan generation/maintenance, boot/time/timezone receivers, notification deep link to the relevant chat message, Android Storage Access Framework for export/import, system photo picker/camera for images.
- **AI gateway:** OpenAI-compatible Chat Completions with SSE streaming and function calling, isolated behind `AiGateway`; provider presets are only starting points.
- **DI:** manual dependency injection through `AppContainer` (`DefaultAppContainer` in production, `TestAppContainer` in tests).
- **Single continuous conversation** with no conversation list; AI writes to goals/todos require confirmation cards and persist across restarts.

## Known limitations

- **Local notifications are best-effort.** There is no backend or FCM push fallback. Doze, exact-alarm restrictions, force-stopping the app, and aggressive OEM battery/autostart policies (Xiaomi, Huawei, OPPO, vivo, etc.) can delay or suppress reminders. Without exact-alarm permission the app falls back to inexact scheduling and explains the trade-off.
- **Physical-device notification behavior** (lock screen, OEM settings, alarm delivery, camera capture) must be verified manually on a real device; the emulator covers UI and logic only.
- **Images are not included in JSON exports.** Messages with images retain a textual placeholder; importing clears existing local image files.
- **Exported JSON is plaintext.** It excludes the API key and image binaries but contains your chat text, goals, persona, memory, and plans; store backups securely.
- **Single user, single conversation, phone-first.** No accounts, cloud sync, multiple conversation threads, tablet/foldable-specific layouts, voice input/output, or document parsing (PDF/Word/notes).
- **No Play Store distribution or CI.** The debug APK with version `0.1.0` is built locally and published manually on GitHub Releases; there is no release signing configuration yet.
- **Model names and provider capabilities can change.** Base URL and model are always editable; the DeepSeek default model (`deepseek-flash`) is a starting point.
- **No automatic deletion or retention expiry.** Chat and images stay on-device until you delete messages or clear all data.
- **Permission-denied behavior:** denying notification permission still generates and stores proactive messages in chat without OS notifications; denying other optional permissions never blocks chat, goals, or local history.

## License

MentorLoop is licensed under the MIT License. See [LICENSE](LICENSE).

---

<a id="chinese"></a>

# 简体中文

[English](#english) | [简体中文](#chinese)

MentorLoop 是一款本地优先的 Android 应用，可将你自己拥有的 OpenAI 兼容模型 API Key（默认预设为 DeepSeek）变成一位面向自驱学习的个人 AI 导师。它把你的目标、待办、导师人设、记忆、聊天记录、图片和每日督导计划保存在设备本地，无账号、无后端、无分析、无遥测。

界面为中文（`MentorLoop · 你的 AI 导师`）；代码、标识符与其他文档为英文，本 README 提供中英双语。

## 下载

预编译 debug APK 发布在 [GitHub Releases](https://github.com/Suran-g/MentorLoop/releases)。MentorLoop 不使用 CI；Release 产物由本地构建后手动上传。

## 功能

- **引导与隐私披露**：说明导师由 AI 生成、哪些内容会发送给你选择的模型服务商，并允许跳过可选权限。
- **自带 Key**：预选 DeepSeek（`https://api.deepseek.com`、`deepseek-flash`）；也提供 OpenAI、Qwen/DashScope 与自定义 OpenAI 兼容服务商，Base URL 和模型名可编辑，API Key 输入框掩码显示，并提供可操作的连接测试。
- **导师人设编辑器**：内置预设（严格教练、温和学长、幽默伙伴），支持复制/空白创建流程、结构化字段（称呼、关系、性格、严格度、说话风格、口头禅、禁用词、示例消息）、可选身份说明、高级安全边界与原始提示词覆盖，以及实时拼装后的 system prompt 预览。
- **流式聊天**：单一连续的导师对话，支持 SSE 流式输出、取消、重试、Markdown/代码块渲染、复制/删除、时间戳、离线横幅，以及可操作的 401/402/429/5xx/网络错误提示。
- **带图片的学习成果**：可附带截图或照片并添加可选说明，支持全屏查看，上传前本地压缩；删除消息时删除本地图片。
- **目标、待办与模板**：目标 CRUD（截止日期/优先级/状态）、考试备考与每日自学模板、关联待办（截止时间、重复规则、预计时长）、完成率与连续学习天数。
- **今日视图**：每日督导计划卡（可编辑问候时间窗/意图、暂停状态、兜底方案），以及今日/逾期待办与快速完成。
- **带确认的 AI 工具**：导师可读取你的目标、待办与记忆，可提议目标/待办变更且必须经你明确确认；也能在你配置的边界内调整每日督导计划，并提供撤销卡片。
- **督导排程与通知**：每天 1–3 次问候，落在随机时间窗内；支持静默时段、暂停/恢复、离线兜底草稿、2 小时后最多一次追问、每日硬上限、夜间计划生成与早间兜底。可选的通知、精确闹钟、电池优化权限均有通俗解释，并提供厂商后台配置指引。
- **结构化记忆与滚动摘要**：通过 `save_memory` 工具保存的记忆事实可在设置中查看、编辑、删除或清空，独立于聊天记录；长对话会生成滚动摘要进入上下文，不使用向量数据库。
- **数据备份与隐私控制**：版本化明文 JSON 导出（不包含 API Key 与图片文件）、经过校验的全量替换导入（先显示摘要并确认）、清空全部数据，以及可在设置中重新查看的隐私说明。
- **浅色/深色编辑风主题**：暖纸/墨色配色搭配克制的朱红强调色、衬线标题、清晰层级，并支持系统大字号。

## 隐私与数据模型

MentorLoop 采用本地优先设计：

- **无账号、无后端、无云同步、无 FCM、无分析、无遥测。** 通过本地构建的 debug APK 分发。
- **离开设备的内容：** 你发送给导师的聊天文字和图片会发送给你配置的模型服务商（例如 DeepSeek），用于生成回复与理解图片。MentorLoop 本身没有服务器。
- **API Key：** 通过 Android Keystore 支持的存储在设备上加密保存；不会写入 Room、日志、错误文本或 JSON 导出。输入框始终掩码显示，且不会预填已保存的 Key。
- **本地存储：**
  - **Room 数据库（v10）**：保存导师人设、目标、待办、消息、待确认操作、督导计划/问候、记忆事实、对话摘要与图片附件元数据。
  - **DataStore**：保存非敏感的服务商设置与督导节奏设置。
  - **应用私有存储**：保存压缩后的 JPEG 图片副本。
  - **Android Keystore**：保存加密后的 API Key。
- **保留策略：** 不会自动删除任何内容。删除带图片的消息会移除本地图片文件；清空全部数据会移除 Room 数据、DataStore 设置、图片、排程/通知与加密 API Key。
- **导出/导入：** 导出会生成版本化的**明文** JSON 文档，包含人设、目标、待办、消息、待确认操作、督导计划、记忆、对话摘要与非敏感设置。图片二进制与 API Key 不会导出；带图片的消息保留文字占位。导入会校验 schema 版本/结构、展示导入摘要、要求显式确认，并在事务中替换全部现有数据，同时保留当前 API Key。更新且不支持的 schema 会被拒绝，不会清空数据。

## 环境要求

- **JDK 21**（例如 `/usr/lib/jvm/java-21-openjdk-amd64`）
- **Android SDK**：包含 compileSdk 36 所需的 platform/build tools，以及运行 Android 8.0+（API 26+；targetSdk 36）的模拟器或真机
- 已配置 `ANDROID_HOME` / `ANDROID_SDK_ROOT`，并有指向 SDK 的 `local.properties`（例如 `sdk.dir=/path/to/Android/Sdk`）
- Gradle Wrapper（`./gradlew`，Gradle 9.6.0）——无需全局安装 Gradle
- 测试：`connectedDebugAndroidTest` 需要模拟器或设备；单元测试在 JVM 上运行

构建使用 AGP 9.5.3 与内置 Kotlin 支持。不要应用 `kotlin.android` 插件。

## 配置 API Key

1. 启动 MentorLoop。可通过 **设置 → 隐私与引导 → 重新查看引导** 进入引导；服务商设置始终可在 **设置 → 模型与接口** 中编辑。
2. 选择服务商预设：
   - **DeepSeek（默认）**：Base URL `https://api.deepseek.com`，模型 `deepseek-flash`
   - **OpenAI**：默认 Base URL/模型预设
   - **Qwen**：DashScope 兼容预设
   - **自定义**：Base URL/模型留空，可填写任意其他 OpenAI 兼容 Chat Completions 端点
   每个预设的 Base URL 与模型名均可编辑。
3. 将 API Key 粘贴到掩码显示的 **API Key** 输入框。
4. 点击 **测试连接** 发送最小请求。成功或具体错误（无效 Key 401、余额不足 402、限流 429、5xx、模型/URL 无效、网络/超时/离线）都会被报告，且不会暴露 Key。
5. 点击 **保存设置**。Key 会通过 Android Keystore 加密，输入框随后清空。

仓库不包含任何 API Key。不要把 Key 提交到仓库，也不要放进项目文件、截图、日志或备份中。

## 构建并安装 debug APK

```bash
export ANDROID_HOME=/path/to/Android/Sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export JAVA_HOME=/path/to/jdk-21

./gradlew assembleDebug --console=plain
```

debug APK 输出路径：

```
app/build/outputs/apk/debug/app-debug.apk
```

安装到已连接的模拟器或设备（包名 `io.github.surang.mentorloop`，版本 `0.1.0` / versionCode `1`）：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.github.surang.mentorloop/.MainActivity
```

从全新状态启动：

```bash
adb shell pm clear io.github.surang.mentorloop
```

## 运行测试与 lint

```bash
# JVM 单元测试（领域逻辑、网关解析、导出编解码、文案、对比度）
./gradlew testDebugUnitTest --console=plain

# 已连接的 Compose/Android 测试（需要运行中的模拟器或设备）
./gradlew connectedDebugAndroidTest --console=plain

# Android lint
./gradlew lintDebug --console=plain

# 完整验证
./gradlew testDebugUnitTest assembleDebug connectedDebugAndroidTest --console=plain
```

已连接测试使用主测试 seam：`MentorLoopRoot` + `TestAppContainer`，注入内存存储、假时钟/随机源、假提醒调度器/通知器/权限状态，以及作为 OpenAI 兼容服务商的 `MockWebServer`。自动化测试套件不需要真实网络或真实 API Key。

## 项目结构与架构

单一 Android 应用模块（`:app`），按层组织：

```
app/src/main/java/io/github/surang/mentorloop/
├── MainActivity.kt / MentorLoopApplication.kt   # Activity、深链处理、应用容器
├── ai/                 # OpenAI 兼容网关（OkHttp、SSE 流式、工具调用、视觉、预设）
├── app/                # AppContainer 接口、DefaultAppContainer（手动 DI）、事务执行器
├── backup/             # 版本化 JSON 导出编解码与 DataBackupManager（导入/清空）
├── data/               # Room 数据库/DAO 存储、DataStore 存储、Keystore API Key 存储、图片存储
├── domain/
│   ├── model/          # MentorProfile、Goal、Todo、SupervisionPlan、MemoryFact 等
│   ├── prompt/         # 提示词/上下文组装、token 预算、裁剪、图片策略
│   ├── supervision/    # 督导引擎、计划生成/校验/编辑、时间计算
│   ├── tools/          # 目标/待办/记忆/计划工具 schema、校验与服务
│   ├── memory/         # 记忆规则、上下文层、工具服务
│   ├── summary/        # 滚动摘要触发与服务
│   ├── goals/          # 目标模板（考试备考、每日自学）
│   └── image/          # 图片校验常量
├── platform/           # 闹钟/WorkManager 接收器与 Worker、通知、权限、图片选择/处理、SAF 备份网关、时钟/随机/网络
└── ui/
    ├── theme/          # 编辑风颜色 token、字体、间距、形状
    ├── components/     # 共享编辑风 UI 基础组件、卡片、聊天气泡、状态视图
    ├── today/          # 今日界面、督导计划控制器、问候编辑器
    ├── chat/           # 单会话聊天界面/控制器
    ├── goals/          # 目标列表/详情、目标与待办编辑器、模板
    ├── settings/       # 服务商、人设、督导、通知、记忆、数据、隐私、关于
    ├── onboarding/     # 五步引导流程
    ├── permissions/    # 权限说明、操作、厂商指引
    ├── persona/        # 引导与设置共用的导师人设编辑器
    └── navigation/     # 顶级目的地
```

关键架构选择：

- **UI：** Jetpack Compose、Material 3、Navigation Compose、单 Activity；界面通过小型控制器/ViewModel 与不可变 UI 模型暴露状态。
- **领域/应用：** 提示词组装、上下文裁剪、督导时间/校验、工具校验、模板、记忆规则与导出/导入编解码均为纯领域规则。
- **数据：** Room 保存持久化实体（schema v10），DataStore 保存设置，Android Keystore 保存 API Key，应用私有文件保存图片。
- **平台：** 有权限时使用 `AlarmManager` 精确闹钟，否则退回非精确/WorkManager 调度；WorkManager 负责计划生成/维护；开机/时间/时区接收器；通知深链到对应聊天消息；Android Storage Access Framework 用于导出/导入；系统照片选择器/相机用于图片。
- **AI 网关：** OpenAI 兼容 Chat Completions，支持 SSE 流式与函数调用，隔离在 `AiGateway` 之后；服务商预设只是起点。
- **依赖注入：** 通过 `AppContainer` 手动依赖注入（生产使用 `DefaultAppContainer`，测试使用 `TestAppContainer`）。
- **单一连续对话**，无会话列表；AI 写入目标/待办需要确认卡片，并跨重启保留待确认操作。

## 已知限制

- **本地通知是尽力而为。** 没有后端或 FCM 推送兜底。Doze、精确闹钟限制、强行停止应用，以及厂商激进省电/自启动策略（小米、华为、OPPO、vivo 等）都可能延迟或抑制提醒。没有精确闹钟权限时，应用会退回非精确调度并解释取舍。
- **真机通知行为**（锁屏、厂商设置、闹钟送达、相机拍摄）必须在真实设备上手动验证；模拟器只覆盖 UI 与逻辑。
- **图片不包含在 JSON 导出中。** 带图片的消息保留文字占位；导入会清理现有本地图片文件。
- **导出的 JSON 是明文。** 不包含 API Key 与图片二进制，但包含聊天文字、目标、人设、记忆与计划；请妥善保管备份。
- **单用户、单会话、手机优先。** 无账号、云同步、多会话线程、平板/折叠屏专属布局、语音输入/输出或文档解析（PDF/Word/笔记）。
- **不上架 Play Store、无 CI。** `0.1.0` debug APK 由本地构建后手动发布到 GitHub Releases；尚无正式发布签名配置。
- **模型名称与服务商能力可能变化。** Base URL 与模型始终可编辑；DeepSeek 默认模型（`deepseek-flash`）只是起点。
- **不自动删除或过期清理。** 聊天与图片会一直保留在设备上，直到你删除消息或清空全部数据。
- **拒绝权限时的行为：** 拒绝通知权限仍会在聊天中生成并保存主动消息，只是不弹系统通知；拒绝其他可选权限永远不会阻塞聊天、目标或本地历史。

## 许可证

MentorLoop 基于 MIT License 开源，详见 [LICENSE](LICENSE)。
