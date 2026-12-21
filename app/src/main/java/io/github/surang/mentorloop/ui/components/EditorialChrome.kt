package io.github.surang.mentorloop.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.util.Locale

@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    color: Color = MentorTheme.colors.hairline,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(MentorSpacing.hairline)
            .background(color),
    )
}

/**
 * Editorial monogram: a fine ring, a geometric serif-inspired M, and a vermilion dot.
 */
@Composable
fun MentorMark(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
) {
    val colors = MentorTheme.colors
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(
            color = colors.ink,
            radius = w * 0.41f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = w * 0.055f),
        )
        val monogram = Path().apply {
            moveTo(w * 0.36f, h * 0.64f)
            lineTo(w * 0.36f, h * 0.36f)
            lineTo(w * 0.50f, h * 0.51f)
            lineTo(w * 0.64f, h * 0.36f)
            lineTo(w * 0.64f, h * 0.64f)
        }
        drawPath(
            path = monogram,
            color = colors.ink,
            style = Stroke(
                width = w * 0.085f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
        drawCircle(
            color = colors.accent,
            radius = w * 0.075f,
            center = Offset(w * 0.80f, h * 0.23f),
        )
    }
}

@Composable
fun Masthead(
    modifier: Modifier = Modifier,
    folio: String = "No. 01",
) {
    val colors = MentorTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MentorMark(size = 28.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MentorTextStyles.eyebrow,
                color = colors.inkMuted,
            )
        }
        Text(
            text = folio,
            style = MentorTextStyles.folio,
            color = colors.inkFaint,
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    latin: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    val colors = MentorTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = latin.uppercase(Locale.ROOT),
                style = MentorTextStyles.eyebrow,
                color = colors.inkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 4.dp),
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = trailing,
                    style = MentorTextStyles.folio,
                    color = colors.inkMuted,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Hairline()
    }
}

/**
 * Short, finite reveal motion so content settles calmly without blocking UI tests.
 */
@Composable
fun Reveal(
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    content: @Composable () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        revealed = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(
            durationMillis = 420,
            delayMillis = delayMillis,
            easing = FastOutSlowInEasing,
        ),
        label = "reveal-alpha",
    )
    val translationY by animateDpAsState(
        targetValue = if (revealed) 0.dp else 10.dp,
        animationSpec = tween(
            durationMillis = 420,
            delayMillis = delayMillis,
            easing = FastOutSlowInEasing,
        ),
        label = "reveal-offset",
    )
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            this.translationY = translationY.toPx()
        },
    ) {
        content()
    }
}
