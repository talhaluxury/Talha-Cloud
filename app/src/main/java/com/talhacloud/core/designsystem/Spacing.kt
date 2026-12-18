package com.talhacloud.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Central spacing scale. Screens use these instead of raw dp literals. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val screenHorizontal = 20.dp
}

/** Central corner radii, also wired into the Material 3 theme. */
object TalhaShapes {
    val small = RoundedCornerShape(12.dp)
    val medium = RoundedCornerShape(18.dp)
    val large = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(50)
}

val TalhaMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = TalhaShapes.small,
    medium = TalhaShapes.medium,
    large = TalhaShapes.large,
    extraLarge = RoundedCornerShape(32.dp),
)
