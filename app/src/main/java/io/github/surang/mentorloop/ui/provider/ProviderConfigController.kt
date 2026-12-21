package io.github.surang.mentorloop.ui.provider

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ai.ConnectionErrorCategory
import io.github.surang.mentorloop.ai.ConnectionTestResult
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialChip
import io.github.surang.mentorloop.ui.components.EditorialTextField
import io.github.surang.mentorloop.ui.theme.MentorColors
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

sealed interface ConnectionTestUiState {
    data object Idle : ConnectionTestUiState
    data object Testing : ConnectionTestUiState
    data object Success : ConnectionTestUiState
    data class Failure(
        val category: ConnectionErrorCategory,
        val httpStatus: Int? = null,
    ) : ConnectionTestUiState
}

enum class ProviderSaveUiState {
    Saved,
    SavedWithKey,
    KeyCleared,
    Failed,
}

@Stable
class ProviderConfigController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    var preset by mutableStateOf(ProviderPreset.DeepSeek)
        private set
    var baseUrl by mutableStateOf(ProviderPreset.DeepSeek.defaultBaseUrl)
        private set
    var model by mutableStateOf(ProviderPreset.DeepSeek.defaultModel)
        private set
    var apiKeyInput by mutableStateOf("")
        private set
    var hasStoredKey by mutableStateOf(false)
        private set
    var testState by mutableStateOf<ConnectionTestUiState>(ConnectionTestUiState.Idle)
        private set
    var saveState by mutableStateOf<ProviderSaveUiState?>(null)
        private set

    private var hydrated = false

    fun hydrate(saved: ProviderSettings) {
        if (!hydrated) {
            hydrated = true
            preset = saved.preset
            baseUrl = saved.baseUrl
            model = saved.model
            return
        }
        if (
            preset == saved.preset &&
            baseUrl == saved.baseUrl &&
            model == saved.model
        ) {
            return
        }
        // Reflect external changes such as replace-all import or clear-all; local saves already
        // update the fields above before writing to the store and therefore no-op here.
        preset = saved.preset
        baseUrl = saved.baseUrl
        model = saved.model
        testState = ConnectionTestUiState.Idle
        saveState = null
    }

    suspend fun refreshStoredKey() {
        hasStoredKey = try {
            !container.apiKeyStore.load().isNullOrBlank()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            false
        }
    }

    fun selectPreset(selected: ProviderPreset) {
        preset = selected
        baseUrl = selected.defaultBaseUrl
        model = selected.defaultModel
        resetFeedback()
    }

    fun updateBaseUrl(value: String) {
        baseUrl = value
        resetFeedback()
    }

    fun updateModel(value: String) {
        model = value
        resetFeedback()
    }

    fun updateApiKey(value: String) {
        apiKeyInput = value
        resetFeedback()
    }

    fun currentSettings(): ProviderSettings = ProviderSettings(
        preset = preset,
        baseUrl = baseUrl.trim(),
        model = model.trim(),
    )

    fun save(onSaved: (() -> Unit)? = null) {
        val settingsToSave = currentSettings()
        val keyToSave = apiKeyInput.trim()
        preset = settingsToSave.preset
        baseUrl = settingsToSave.baseUrl
        model = settingsToSave.model
        scope.launch {
            try {
                container.providerSettingsStore.save(settingsToSave)
                if (keyToSave.isNotEmpty()) {
                    container.apiKeyStore.save(keyToSave)
                    apiKeyInput = ""
                    hasStoredKey = true
                    saveState = ProviderSaveUiState.SavedWithKey
                } else {
                    hasStoredKey = !container.apiKeyStore.load().isNullOrBlank()
                    saveState = ProviderSaveUiState.Saved
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                saveState = ProviderSaveUiState.Failed
            }
            onSaved?.invoke()
        }
    }

    fun clearApiKey() {
        apiKeyInput = ""
        scope.launch {
            try {
                container.apiKeyStore.clear()
                hasStoredKey = false
                saveState = ProviderSaveUiState.KeyCleared
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                saveState = ProviderSaveUiState.Failed
            }
            testState = ConnectionTestUiState.Idle
        }
    }

    fun testConnection() {
        if (testState == ConnectionTestUiState.Testing) return
        val base = baseUrl.trim()
        val modelName = model.trim()
        val typedKey = apiKeyInput.trim()
        if (base.isEmpty()) {
            testState = ConnectionTestUiState.Failure(ConnectionErrorCategory.InvalidBaseUrl)
            return
        }
        if (modelName.isEmpty()) {
            testState = ConnectionTestUiState.Failure(ConnectionErrorCategory.InvalidModelOrRequest)
            return
        }
        testState = ConnectionTestUiState.Testing
        scope.launch {
            val key = typedKey.ifEmpty { container.apiKeyStore.load().orEmpty().trim() }
            if (key.isEmpty()) {
                testState = ConnectionTestUiState.Failure(ConnectionErrorCategory.MissingApiKey)
                return@launch
            }
            testState = try {
                when (val result = container.aiGateway.testConnection(base, modelName, key)) {
                    ConnectionTestResult.Success -> ConnectionTestUiState.Success
                    is ConnectionTestResult.Failure -> ConnectionTestUiState.Failure(
                        category = result.category,
                        httpStatus = result.httpStatus,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ConnectionTestUiState.Failure(ConnectionErrorCategory.NetworkFailure)
            }
        }
    }

    private fun resetFeedback() {
        testState = ConnectionTestUiState.Idle
        saveState = null
    }
}

@Composable
fun rememberProviderConfigController(container: AppContainer): ProviderConfigController {
    val scope = rememberCoroutineScope()
    val controller = remember(container) { ProviderConfigController(container, scope) }
    val savedSettings by container.providerSettingsStore.settings.collectAsState(initial = null)
    LaunchedEffect(savedSettings) {
        savedSettings?.let { controller.hydrate(it) }
    }
    LaunchedEffect(controller) {
        controller.refreshStoredKey()
    }
    return controller
}

@StringRes
fun ProviderPreset.labelRes(): Int = when (this) {
    ProviderPreset.DeepSeek -> R.string.provider_deepseek
    ProviderPreset.OpenAi -> R.string.provider_openai
    ProviderPreset.Qwen -> R.string.provider_qwen
    ProviderPreset.Custom -> R.string.provider_custom
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderConfigPanel(
    controller: ProviderConfigController,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    footnote: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.onboarding_provider_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.sm))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            ProviderPreset.entries.forEach { option ->
                EditorialChip(
                    text = stringResource(option.labelRes()),
                    selected = option == controller.preset,
                    onClick = { controller.selectPreset(option) },
                    testTag = "$testTagPrefix-provider-${option.id}",
                )
            }
        }
        Spacer(Modifier.height(spacing.lg))
        EditorialTextField(
            value = controller.baseUrl,
            onValueChange = controller::updateBaseUrl,
            label = stringResource(R.string.onboarding_api_url_label),
            placeholder = stringResource(R.string.onboarding_api_url_placeholder),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            testTag = "$testTagPrefix-api-url",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = controller.model,
            onValueChange = controller::updateModel,
            label = stringResource(R.string.onboarding_model_label),
            placeholder = stringResource(R.string.onboarding_model_placeholder),
            testTag = "$testTagPrefix-model",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = controller.apiKeyInput,
            onValueChange = controller::updateApiKey,
            label = stringResource(R.string.onboarding_api_key_label),
            placeholder = stringResource(R.string.onboarding_api_key_placeholder),
            helper = if (controller.hasStoredKey) {
                stringResource(R.string.provider_api_key_helper_saved)
            } else {
                stringResource(R.string.provider_api_key_helper)
            },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            testTag = "$testTagPrefix-api-key",
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = if (controller.hasStoredKey) {
                stringResource(R.string.provider_key_status_saved)
            } else {
                stringResource(R.string.provider_key_status_missing)
            },
            style = MentorTextStyles.window,
            color = if (controller.hasStoredKey) colors.accent else colors.inkFaint,
            modifier = Modifier.testTag("$testTagPrefix-key-status"),
        )
        Spacer(Modifier.height(spacing.lg))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            EditorialButton(
                text = stringResource(R.string.provider_save_settings),
                onClick = { controller.save() },
                style = EditorialButtonStyle.Primary,
                testTag = "$testTagPrefix-save",
            )
            EditorialButton(
                text = stringResource(R.string.provider_test_connection),
                onClick = { controller.testConnection() },
                style = EditorialButtonStyle.Secondary,
                enabled = controller.testState != ConnectionTestUiState.Testing,
                testTag = "$testTagPrefix-test-connection",
            )
            EditorialButton(
                text = stringResource(R.string.provider_clear_key),
                onClick = { controller.clearApiKey() },
                style = EditorialButtonStyle.Quiet,
                enabled = controller.hasStoredKey || controller.apiKeyInput.isNotEmpty(),
                testTag = "$testTagPrefix-clear-key",
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = connectionStatusText(controller.testState),
            style = MentorTextStyles.window,
            color = connectionStatusColor(controller.testState, colors),
            modifier = Modifier.testTag("$testTagPrefix-test-status"),
        )
        controller.saveState?.let { state ->
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = saveStatusText(state),
                style = MentorTextStyles.window,
                color = if (state == ProviderSaveUiState.Failed) colors.accent else colors.inkMuted,
                modifier = Modifier.testTag("$testTagPrefix-save-status"),
            )
        }
        if (footnote != null) {
            Spacer(Modifier.height(spacing.md))
            Text(
                text = footnote,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkFaint,
            )
        }
    }
}

@Composable
private fun connectionStatusText(state: ConnectionTestUiState): String = when (state) {
    ConnectionTestUiState.Idle -> stringResource(R.string.provider_test_initial)
    ConnectionTestUiState.Testing -> stringResource(R.string.provider_test_loading)
    ConnectionTestUiState.Success -> stringResource(R.string.provider_test_success)
    is ConnectionTestUiState.Failure -> stringResource(state.category.messageRes())
}

private fun connectionStatusColor(state: ConnectionTestUiState, colors: MentorColors) = when (state) {
    ConnectionTestUiState.Idle -> colors.inkFaint
    ConnectionTestUiState.Testing -> colors.inkMuted
    ConnectionTestUiState.Success -> colors.ink
    is ConnectionTestUiState.Failure -> colors.accent
}

@StringRes
private fun ConnectionErrorCategory.messageRes(): Int = when (this) {
    ConnectionErrorCategory.InvalidApiKey -> R.string.provider_test_error_invalid_key
    ConnectionErrorCategory.InvalidModelOrRequest -> R.string.provider_test_error_invalid_model
    ConnectionErrorCategory.RateLimited -> R.string.provider_test_error_rate_limited
    ConnectionErrorCategory.InsufficientBalance -> R.string.provider_test_error_insufficient_balance
    ConnectionErrorCategory.ProviderError -> R.string.provider_test_error_provider
    ConnectionErrorCategory.NetworkFailure -> R.string.provider_test_error_network
    ConnectionErrorCategory.Timeout -> R.string.provider_test_error_timeout
    ConnectionErrorCategory.InvalidBaseUrl -> R.string.provider_test_error_invalid_url
    ConnectionErrorCategory.MissingApiKey -> R.string.provider_test_error_missing_key
    ConnectionErrorCategory.Offline -> R.string.provider_test_error_offline
}

@Composable
private fun saveStatusText(state: ProviderSaveUiState): String = when (state) {
    ProviderSaveUiState.Saved -> stringResource(R.string.provider_save_done)
    ProviderSaveUiState.SavedWithKey -> stringResource(R.string.provider_save_with_key_done)
    ProviderSaveUiState.KeyCleared -> stringResource(R.string.provider_key_cleared_done)
    ProviderSaveUiState.Failed -> stringResource(R.string.provider_save_failed)
}
