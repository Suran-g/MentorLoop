package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme

@Composable
fun LoadingState(
    label: String,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    Column(
        modifier = tagged
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(vertical = spacing.huge, horizontal = spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color = colors.accent, size = 6.dp)
            Spacer(Modifier.width(6.dp))
            Dot(color = colors.inkFaint, size = 6.dp)
            Spacer(Modifier.width(6.dp))
            Dot(color = colors.hairline, size = 6.dp)
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTestTag: String? = null,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    Column(
        modifier = tagged
            .fillMaxWidth()
            .padding(vertical = spacing.xxxl, horizontal = spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(colors.surfaceMuted)
                .border(1.dp, colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            MentorMark(size = 24.dp)
        }
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(spacing.lg))
            EditorialButton(
                text = actionLabel,
                onClick = onAction,
                style = EditorialButtonStyle.Secondary,
                testTag = actionTestTag,
            )
        }
    }
}

@Composable
fun ErrorState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTestTag: String? = null,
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
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(color = colors.accent, size = 6.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "ERROR",
                style = MentorTextStyles.eyebrow,
                color = colors.accent,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(spacing.md))
            EditorialButton(
                text = actionLabel,
                onClick = onAction,
                style = EditorialButtonStyle.Secondary,
                testTag = actionTestTag,
            )
        }
    }
}
