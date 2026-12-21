package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.ui.navigation.TopLevelDestination

/**
 * Custom line glyphs for the bottom navigation, keeping the chrome away from stock Material icons.
 */
@Composable
fun DestinationGlyph(
    destination: TopLevelDestination,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.6.dp.toPx()
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        when (destination) {
            TopLevelDestination.Today -> {
                drawCircle(
                    color = color,
                    radius = w * 0.26f,
                    center = Offset(w * 0.5f, h * 0.42f),
                    style = stroke,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.12f, h * 0.82f),
                    end = Offset(w * 0.88f, h * 0.82f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }

            TopLevelDestination.Chat -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, h * 0.16f),
                    size = Size(w * 0.76f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.2f, w * 0.2f),
                    style = stroke,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.34f, h * 0.70f),
                    end = Offset(w * 0.28f, h * 0.88f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.28f, h * 0.88f),
                    end = Offset(w * 0.50f, h * 0.70f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )
            }

            TopLevelDestination.Goals -> {
                drawCircle(
                    color = color,
                    radius = w * 0.36f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke,
                )
                drawCircle(
                    color = color,
                    radius = w * 0.16f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke,
                )
                drawCircle(
                    color = color,
                    radius = w * 0.055f,
                    center = Offset(w * 0.5f, h * 0.5f),
                )
            }

            TopLevelDestination.Settings -> {
                val rows = listOf(0.24f to 0.36f, 0.50f to 0.66f, 0.76f to 0.44f)
                rows.forEach { (yFraction, knobFraction) ->
                    val y = h * yFraction
                    drawLine(
                        color = color,
                        start = Offset(w * 0.12f, y),
                        end = Offset(w * 0.88f, y),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = color,
                        radius = w * 0.085f,
                        center = Offset(w * knobFraction, y),
                    )
                }
            }
        }
    }
}
