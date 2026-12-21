package io.github.surang.mentorloop.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Restrained radii: mostly sharp editorial corners with one soft card radius.
 */
object MentorShapes {
    val xs = RoundedCornerShape(2.dp)
    val sm = RoundedCornerShape(4.dp)
    val md = RoundedCornerShape(10.dp)
    val lg = RoundedCornerShape(16.dp)
    val pill = RoundedCornerShape(50)

    val material = Shapes(
        extraSmall = xs,
        small = sm,
        medium = md,
        large = lg,
        extraLarge = lg,
    )
}
