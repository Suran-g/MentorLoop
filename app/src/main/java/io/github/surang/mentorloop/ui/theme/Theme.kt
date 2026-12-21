package io.github.surang.mentorloop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

object MentorTheme {
    val colors: MentorColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMentorColors.current

    val typography: Typography
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography

    val spacing: MentorSpacing
        get() = MentorSpacing

    val shapes: MentorShapes
        get() = MentorShapes
}

@Composable
fun MentorLoopTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) MentorDarkColors else MentorLightColors
    CompositionLocalProvider(LocalMentorColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(),
            typography = MentorTypography,
            shapes = MentorShapes.material,
            content = content,
        )
    }
}
