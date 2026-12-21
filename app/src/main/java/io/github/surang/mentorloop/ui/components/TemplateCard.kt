package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme

@Composable
fun TemplateCard(
    index: String,
    title: String,
    description: String,
    meta: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    Column(
        modifier = tagged
            .fillMaxWidth()
            .clip(MentorShapes.md)
            .background(colors.surface)
            .border(1.dp, colors.hairline, MentorShapes.md)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(spacing.lg),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = index,
                style = MentorTextStyles.folio,
                color = colors.accent,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "TEMPLATE",
                style = MentorTextStyles.eyebrow,
                color = colors.inkFaint,
            )
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = meta,
            style = MentorTextStyles.window,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(spacing.md))
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
            )
            Spacer(Modifier.width(MentorSpacing.sm))
            Text(
                text = "→",
                style = MaterialTheme.typography.titleMedium,
                color = colors.accent,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}
