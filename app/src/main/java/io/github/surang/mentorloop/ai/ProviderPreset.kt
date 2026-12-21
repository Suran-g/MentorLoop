package io.github.surang.mentorloop.ai

/**
 * Built-in OpenAI-compatible provider presets. Base URL and model stay editable in the UI for
 * every preset; these values are only starting points.
 */
enum class ProviderPreset(
    val id: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
) {
    DeepSeek(
        id = "deepseek",
        defaultBaseUrl = "https://api.deepseek.com",
        defaultModel = "deepseek-flash",
    ),
    OpenAi(
        id = "openai",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
    ),
    Qwen(
        id = "qwen",
        defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-plus",
    ),
    Custom(
        id = "custom",
        defaultBaseUrl = "",
        defaultModel = "",
    ),
}
