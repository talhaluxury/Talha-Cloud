package com.talhacloud.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Deep navy-to-purple gradient with soft glows. Wraps the whole app. */
@Composable
fun TalhaBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BackgroundTop, BackgroundMid, BackgroundBottom)))
            .drawBehind {
                val topCenter = Offset(size.width * 0.15f, size.height * 0.05f)
                drawCircle(
                    brush = Brush.radialGradient(listOf(PurpleGlow.copy(alpha = 0.45f), Color.Transparent), topCenter, size.width * 0.9f),
                    radius = size.width * 0.9f,
                    center = topCenter,
                )
                val bottomCenter = Offset(size.width * 0.9f, size.height * 0.95f)
                drawCircle(
                    brush = Brush.radialGradient(listOf(Magenta.copy(alpha = 0.18f), Color.Transparent), bottomCenter, size.width * 0.8f),
                    radius = size.width * 0.8f,
                    center = bottomCenter,
                )
            },
        content = content,
    )
}

/** Translucent glass-style card with a subtle gradient border. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = TalhaShapes.large,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val clickModifier = if (onClick != null) Modifier.pressClickable(Role.Button, onClick) else Modifier
    Column(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.04f))), shape)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f))), shape)
            .then(clickModifier)
            .padding(contentPadding),
        content = content,
    )
}

/** Primary coral-to-orange call-to-action button. */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val shape = TalhaShapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Coral, Orange)), shape)
            .pressClickable(Role.Button, onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

/** Rounded gradient square holding a white icon. */
@Composable
fun GradientIconBox(
    icon: ImageVector,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 24.dp,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

/** Switch themed for the coral accent. Pass a null [onCheckedChange] when the parent row is toggleable. */
@Composable
fun GlassSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = Coral,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White.copy(alpha = 0.9f),
            uncheckedTrackColor = Color.White.copy(alpha = 0.15f),
            uncheckedBorderColor = Color.Transparent,
            disabledCheckedThumbColor = Color.White.copy(alpha = 0.7f),
            disabledCheckedTrackColor = Coral.copy(alpha = 0.5f),
            disabledCheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, modifier: Modifier = Modifier, description: String? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(150.dp)
                .drawBehind { drawCircle(Brush.radialGradient(listOf(PurpleGlow.copy(alpha = 0.5f), Color.Transparent))) },
            contentAlignment = Alignment.Center,
        ) {
            GradientIconBox(icon, BrandGradient, size = 76.dp, iconSize = 38.dp)
        }
        Spacer(Modifier.size(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, textAlign = TextAlign.Center)
        if (description != null) {
            Spacer(Modifier.size(6.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, textAlign = TextAlign.Center)
        }
    }
}

private val RingColors = listOf(BlueGlow, PurpleGlow, Magenta, Coral)

private fun ringColor(fraction: Float): Color {
    val scaled = fraction.coerceIn(0f, 1f) * (RingColors.size - 1)
    val index = scaled.toInt().coerceAtMost(RingColors.size - 2)
    return lerp(RingColors[index], RingColors[index + 1], scaled - index)
}

/**
 * Glowing dotted circular storage visual. [progress] is 0f..1f. Pass 0f while no storage data
 * exists (not connected); unfilled dots are dimmed. Progress changes animate.
 */
@Composable
fun StorageRing(progress: Float, modifier: Modifier = Modifier) {
    val animatedProgress by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing), label = "ringProgress")
    val transition = rememberInfiniteTransition(label = "ringGlow")
    val glow by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val half = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(listOf(PurpleGlow.copy(alpha = glow), Color.Transparent), center, half),
            radius = half,
            center = center,
        )
        drawDots(center, half - 12.dp.toPx(), 72, 4.5.dp.toPx(), animatedProgress, 0f)
        drawDots(center, half - 30.dp.toPx(), 56, 2.8.dp.toPx(), animatedProgress, 0.5f)
    }
}

private fun DrawScope.drawDots(center: Offset, radius: Float, count: Int, maxDot: Float, progress: Float, phase: Float) {
    for (i in 0 until count) {
        val fraction = i / count.toFloat()
        val angle = Math.toRadians(-90.0 + 360.0 * fraction)
        val position = Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat())
        val lit = fraction < progress
        val wobble = 0.55f + 0.45f * abs(sin(i * 0.8f + phase * 3f))
        drawCircle(
            color = ringColor(fraction).copy(alpha = if (lit) 1f else 0.4f),
            radius = maxDot * wobble / 2f,
            center = position,
        )
    }
}

/** Outlined secondary button (glass fill, purple border). */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val shape = TalhaShapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f), shape)
            .border(1.dp, PurpleLight.copy(alpha = 0.5f), shape)
            .pressClickable(Role.Button, onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = PurpleLight, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), color = TextPrimary, fontWeight = FontWeight.SemiBold)
    }
}

/** Small pill used for status ("Not connected") and "Coming soon" labels. */
@Composable
fun StatusPill(text: String, modifier: Modifier = Modifier, color: Color = TextSecondary) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .clip(TalhaShapes.pill)
            .background(color.copy(alpha = 0.14f), TalhaShapes.pill)
            .border(1.dp, color.copy(alpha = 0.3f), TalhaShapes.pill)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
