package io.github.surang.mentorloop.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialCard
import io.github.surang.mentorloop.ui.components.EditorialNoticeDialog
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.ListRow
import io.github.surang.mentorloop.ui.components.Masthead
import io.github.surang.mentorloop.ui.components.MentorMark
import io.github.surang.mentorloop.ui.components.Reveal
import io.github.surang.mentorloop.ui.components.SectionHeader
import io.github.surang.mentorloop.ui.permissions.PermissionGuidanceItems
import io.github.surang.mentorloop.ui.persona.MentorPersonaEditor
import io.github.surang.mentorloop.ui.persona.originLabelRes
import io.github.surang.mentorloop.ui.persona.rememberPersonaController
import io.github.surang.mentorloop.ui.provider.ProviderConfigPanel
import io.github.surang.mentorloop.ui.provider.rememberProviderConfigController
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import kotlinx.coroutines.launch

private data class NoticeContent(
    val title: String,
    val body: String,
)

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenOnboarding: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val providerController = rememberProviderConfigController(container)
    val personaController = rememberPersonaController(container)
    val previewNow = remember(container) { container.clock.localDateTime() }
    val personaProfile = personaController.profile
    val personaName = personaProfile.name.ifBlank { stringResource(R.string.persona_editor_unnamed) }
    var notice by remember { mutableStateOf<NoticeContent?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(MentorLoopTestTags.SETTINGS_SCREEN)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal),
    ) {
        Spacer(Modifier.height(spacing.md))
        Reveal(delayMillis = 0) {
            Masthead(folio = "No. 04")
        }
        Spacer(Modifier.height(spacing.xxxl))
        Reveal(delayMillis = 60) {
            Column {
                Text(
                    text = stringResource(R.string.settings_latin),
                    style = MentorTextStyles.eyebrow,
                    color = colors.accent,
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.ink,
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkMuted,
                )
            }
        }
        Spacer(Modifier.height(spacing.xxxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_model),
            latin = stringResource(R.string.settings_section_model_latin),
        ) {
            ProviderConfigPanel(
                controller = providerController,
                testTagPrefix = "settings",
                modifier = Modifier.padding(spacing.lg),
                footnote = stringResource(R.string.settings_api_footnote),
            )
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_persona),
            latin = stringResource(R.string.settings_section_persona_latin),
        ) {
            ListRow(
                title = stringResource(R.string.settings_persona_current),
                subtitle = stringResource(
                    R.string.persona_editor_current_summary,
                    personaName,
                    personaProfile.strictness,
                ),
                trailing = stringResource(originLabelRes(personaProfile.presetOrigin)),
                showChevron = false,
                testTag = "settings-persona-current",
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_persona_style),
                subtitle = personaProfile.speakingStyle.ifBlank {
                    stringResource(R.string.persona_editor_style_unset)
                },
                showChevron = false,
                testTag = "settings-persona-style",
            )
            Hairline()
            Column(modifier = Modifier.padding(spacing.lg)) {
                MentorPersonaEditor(
                    controller = personaController,
                    testTagPrefix = "settings-persona",
                    showSaveButton = true,
                    now = previewNow,
                    zone = container.clock.zone,
                )
            }
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_supervision),
            latin = stringResource(R.string.settings_section_supervision_latin),
        ) {
            SupervisionSettingsContent(container = container)
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_notifications),
            latin = stringResource(R.string.settings_section_notifications_latin),
        ) {
            PermissionGuidanceItems(
                container = container,
                testTagPrefix = "settings",
            )
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_memory),
            latin = stringResource(R.string.settings_section_memory_latin),
        ) {
            MemorySettingsContent(container = container)
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_data),
            latin = stringResource(R.string.settings_section_data_latin),
        ) {
            DataSettingsContent(
                container = container,
                onDataReplaced = {
                    scope.launch { providerController.refreshStoredKey() }
                },
            )
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_privacy),
            latin = stringResource(R.string.settings_section_privacy_latin),
        ) {
            ListRow(
                title = stringResource(R.string.settings_privacy_disclosure),
                subtitle = stringResource(R.string.settings_privacy_disclosure_subtitle),
                trailing = stringResource(R.string.settings_view_action),
                onClick = {
                    notice = NoticeContent(
                        title = resources.getString(R.string.settings_privacy_disclosure),
                        body = resources.getString(R.string.settings_privacy_disclosure_body),
                    )
                },
                showChevron = false,
                testTag = MentorLoopTestTags.SETTINGS_PRIVACY,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_reopen_onboarding),
                subtitle = stringResource(R.string.settings_reopen_onboarding_subtitle),
                trailing = stringResource(R.string.settings_enter_action),
                onClick = onOpenOnboarding,
                testTag = MentorLoopTestTags.SETTINGS_REOPEN_ONBOARDING,
            )
        }
        Spacer(Modifier.height(spacing.xxl))

        SettingsSection(
            title = stringResource(R.string.settings_section_about),
            latin = stringResource(R.string.settings_section_about_latin),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.lg, vertical = spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MentorMark(size = 30.dp)
                Spacer(Modifier.width(spacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.app_subtitle),
                        style = MentorTextStyles.eyebrow,
                        color = colors.inkMuted,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_version_tag),
                    style = MentorTextStyles.eyebrow,
                    color = colors.inkFaint,
                )
            }
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_about_version),
                subtitle = stringResource(R.string.settings_about_version_value),
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_about_package),
                subtitle = stringResource(R.string.settings_about_package_value),
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_about_local_first),
                subtitle = stringResource(R.string.settings_about_local_first_value),
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_about_license),
                subtitle = stringResource(R.string.settings_about_license_value),
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.settings_about_privacy),
                subtitle = stringResource(R.string.settings_about_privacy_subtitle),
                trailing = stringResource(R.string.settings_view_action),
                onClick = {
                    notice = NoticeContent(
                        title = resources.getString(R.string.settings_privacy_disclosure),
                        body = resources.getString(R.string.settings_privacy_disclosure_body),
                    )
                },
                showChevron = false,
                testTag = MentorLoopTestTags.SETTINGS_ABOUT_PRIVACY,
            )
        }
        Spacer(Modifier.height(spacing.xxxl))
        Hairline()
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.settings_footer),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(spacing.xxxl))
    }

    notice?.let { content ->
        EditorialNoticeDialog(
            title = content.title,
            body = content.body,
            onDismiss = { notice = null },
            modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_PRIVACY_DIALOG),
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    latin: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = MentorTheme.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, latin = latin)
        Spacer(Modifier.height(spacing.md))
        EditorialCard(contentPadding = 0.dp, content = content)
    }
}
