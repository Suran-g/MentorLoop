package io.github.surang.mentorloop.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.Dot
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialCard
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.ListRow
import io.github.surang.mentorloop.ui.components.MentorMark
import io.github.surang.mentorloop.ui.permissions.PermissionGuidanceItems
import io.github.surang.mentorloop.ui.persona.MentorPersonaEditor
import io.github.surang.mentorloop.ui.persona.PersonaController
import io.github.surang.mentorloop.ui.persona.rememberPersonaController
import io.github.surang.mentorloop.ui.provider.ProviderConfigController
import io.github.surang.mentorloop.ui.provider.ProviderConfigPanel
import io.github.surang.mentorloop.ui.provider.labelRes
import io.github.surang.mentorloop.ui.provider.rememberProviderConfigController
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import io.github.surang.mentorloop.ui.today.TodayCopy
import java.time.LocalDateTime
import java.time.ZoneId

private const val STEP_COUNT = 5

@Composable
fun OnboardingScreen(
    container: AppContainer,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val providerController = rememberProviderConfigController(container)
    val personaController = rememberPersonaController(container)
    val previewNow = remember(container) { container.clock.localDateTime() }
    val previewZone = container.clock.zone
    var step by rememberSaveable { mutableIntStateOf(0) }

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .testTag(MentorLoopTestTags.ONBOARDING_SCREEN),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal)
                .padding(top = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MentorMark(size = 24.dp)
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(spacing.sm))
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(MentorShapes.sm)
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(horizontal = spacing.sm)
                    .testTag(MentorLoopTestTags.ONBOARDING_SKIP),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkMuted,
                )
            }
        }
        Spacer(Modifier.height(spacing.xs))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(STEP_COUNT) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .clip(MentorShapes.pill)
                            .background(if (index <= step) colors.accent else colors.hairline),
                    )
                }
            }
            Spacer(Modifier.width(spacing.md))
            Text(
                text = stringResource(R.string.onboarding_step_progress, step + 1, STEP_COUNT),
                style = MentorTextStyles.eyebrow,
                color = colors.inkFaint,
            )
        }
        Spacer(Modifier.height(spacing.md))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (step) {
                0 -> WelcomeStep()
                1 -> ApiStep(controller = providerController)

                2 -> PersonaStep(
                    controller = personaController,
                    now = previewNow,
                    zone = previewZone,
                )

                3 -> PermissionsStep(container = container)
                4 -> ReadyStep(
                    container = container,
                    provider = providerController.preset,
                    model = providerController.model,
                    personaName = personaController.profile.name,
                )
            }
        }

        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                EditorialButton(
                    text = stringResource(R.string.onboarding_back),
                    onClick = { step -= 1 },
                    style = EditorialButtonStyle.Quiet,
                    testTag = MentorLoopTestTags.ONBOARDING_BACK,
                )
            }
            Spacer(Modifier.weight(1f))
            when (step) {
                0 -> EditorialButton(
                    text = stringResource(R.string.onboarding_start),
                    onClick = { step = 1 },
                    testTag = MentorLoopTestTags.ONBOARDING_NEXT,
                )

                in 1 until STEP_COUNT - 1 -> EditorialButton(
                    text = stringResource(R.string.onboarding_next),
                    onClick = {
                        when (step) {
                            1 -> {
                                providerController.save()
                                step += 1
                            }

                            2 -> personaController.save {
                                if (step == 2) step = 3
                            }

                            else -> step += 1
                        }
                    },
                    testTag = MentorLoopTestTags.ONBOARDING_NEXT,
                )

                else -> EditorialButton(
                    text = stringResource(R.string.onboarding_finish),
                    onClick = onFinish,
                    testTag = MentorLoopTestTags.ONBOARDING_FINISH,
                )
            }
        }
    }
}

@Composable
private fun StepColumn(content: @Composable () -> Unit) {
    val spacing = MentorTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal)
            .padding(top = spacing.xl, bottom = spacing.xxl),
    ) {
        content()
    }
}

@Composable
private fun StepHeader(
    latin: String,
    title: String,
    body: String,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Text(
        text = latin,
        style = MentorTextStyles.eyebrow,
        color = colors.accent,
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = title,
        style = MaterialTheme.typography.headlineLarge,
        color = colors.ink,
    )
    Spacer(Modifier.height(spacing.sm))
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.inkMuted,
    )
}

@Composable
private fun WelcomeStep() {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    StepColumn {
        Spacer(Modifier.height(spacing.sm))
        MentorMark(size = 52.dp)
        Spacer(Modifier.height(spacing.xl))
        Text(
            text = stringResource(R.string.onboarding_welcome_latin),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = stringResource(R.string.onboarding_welcome_title),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.onboarding_welcome_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(color = colors.accent, size = 6.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.onboarding_disclosure_title),
                    style = MentorTextStyles.eyebrow,
                    color = colors.accent,
                )
            }
            Spacer(Modifier.height(spacing.md))
            DisclosureBullet(stringResource(R.string.onboarding_disclosure_ai))
            Spacer(Modifier.height(spacing.sm))
            DisclosureBullet(stringResource(R.string.onboarding_disclosure_network))
            Spacer(Modifier.height(spacing.sm))
            DisclosureBullet(stringResource(R.string.onboarding_disclosure_local))
            Spacer(Modifier.height(spacing.sm))
            DisclosureBullet(stringResource(R.string.onboarding_disclosure_no_tracking))
        }
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.onboarding_welcome_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
    }
}

@Composable
private fun DisclosureBullet(text: String) {
    val colors = MentorTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        Dot(
            color = colors.accent,
            size = 4.dp,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ApiStep(controller: ProviderConfigController) {
    val spacing = MentorTheme.spacing
    StepColumn {
        StepHeader(
            latin = stringResource(R.string.onboarding_api_latin),
            title = stringResource(R.string.onboarding_api_title),
            body = stringResource(R.string.onboarding_api_body),
        )
        Spacer(Modifier.height(spacing.xl))
        ProviderConfigPanel(
            controller = controller,
            testTagPrefix = "onboarding",
            footnote = stringResource(R.string.onboarding_api_footnote),
        )
    }
}

@Composable
private fun PersonaStep(
    controller: PersonaController,
    now: LocalDateTime?,
    zone: ZoneId?,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    StepColumn {
        StepHeader(
            latin = stringResource(R.string.onboarding_persona_latin),
            title = stringResource(R.string.onboarding_persona_title),
            body = stringResource(R.string.onboarding_persona_body),
        )
        Spacer(Modifier.height(spacing.xl))
        MentorPersonaEditor(
            controller = controller,
            testTagPrefix = "onboarding-persona",
            now = now,
            zone = zone,
        )
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.onboarding_persona_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
    }
}

@Composable
private fun PermissionsStep(container: AppContainer) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    StepColumn {
        StepHeader(
            latin = stringResource(R.string.onboarding_permissions_latin),
            title = stringResource(R.string.onboarding_permissions_title),
            body = stringResource(R.string.onboarding_permissions_body),
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialCard(contentPadding = 0.dp) {
            PermissionGuidanceItems(
                container = container,
                testTagPrefix = "onboarding",
            )
        }
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.onboarding_permissions_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
    }
}

@Composable
private fun ReadyStep(
    container: AppContainer,
    provider: ProviderPreset,
    model: String,
    personaName: String,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val providerName = stringResource(provider.labelRes())
    val resolvedPersonaName = personaName.ifBlank { stringResource(R.string.persona_editor_unnamed) }
    val schedule by container.supervisionScheduleStore.schedule.collectAsState(
        initial = SupervisionSchedule(),
    )
    val windows = schedule.activeWindows().joinToString(" / ") { window ->
        TodayCopy.formatWindow(window.start, window.end)
    }
    val rhythmValue = if (schedule.paused) {
        stringResource(R.string.onboarding_summary_rhythm_paused)
    } else {
        stringResource(
            R.string.onboarding_summary_rhythm_value,
            schedule.checkinsPerDay,
            windows,
        )
    }
    StepColumn {
        StepHeader(
            latin = stringResource(R.string.onboarding_ready_latin),
            title = stringResource(R.string.onboarding_ready_title),
            body = stringResource(R.string.onboarding_ready_body),
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialCard(contentPadding = 0.dp) {
            ListRow(
                title = stringResource(R.string.onboarding_summary_model),
                subtitle = stringResource(
                    R.string.onboarding_summary_model_value,
                    providerName,
                    model.ifBlank { "—" },
                ),
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.onboarding_summary_persona),
                subtitle = stringResource(
                    R.string.onboarding_summary_persona_value,
                    resolvedPersonaName,
                ),
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.onboarding_summary_rhythm),
                subtitle = rhythmValue,
                showChevron = false,
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.onboarding_summary_privacy),
                subtitle = stringResource(R.string.onboarding_summary_privacy_value),
                showChevron = false,
            )
        }
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.onboarding_ready_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
    }
}
