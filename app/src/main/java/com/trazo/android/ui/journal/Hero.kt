package com.trazo.android.ui.journal

import com.trazo.android.ui.theme.TrazoTheme
import com.trazo.android.ui.theme.brandStroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Colours of the showpiece surfaces. They keep the dark look of the brand in either theme, so their text is always legible. */
internal object HeroColors {
    val Top = Color(0xFF17336B)
    val Bottom = Color(0xFF0C1530)
    val Text = Color(0xFFF2F6FC)
    val Soft = Color(0xFFC3D2E6)
    val Accent = Color(0xFF6FA8FF)
    val Good = Color(0xFF7FD6A8)
}

/** A hexagon around [center], point up: the badge of the app. */
internal fun hexagonPath(center: Offset, radius: Float): Path = Path().apply {
    for (i in 0..5) {
        val angle = Math.toRadians(60.0 * i - 90)
        val x = center.x + radius * cos(angle).toFloat()
        val y = center.y + radius * sin(angle).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** The two slanted strokes of the brand in the top right corner. */
internal fun DrawScope.brandStrokes(width: Float, height: Float, alpha: Float = 0.16f, top: Float = 0f) {
    listOf(0f to 1f, width * 0.75f to 0.55f).forEach { (shift, strength) ->
        val right = size.width - shift
        drawPath(Path().apply {
            moveTo(right - width * 0.5f, top); lineTo(right, top)
            lineTo(right - width, top + height); lineTo(right - width * 1.5f, top + height); close()
        }, Color.White.copy(alpha = alpha * strength))
    }
}

/** The card that carries the figure that matters on a screen. */
@Composable
internal fun HeroCard(
    modifier: Modifier = Modifier,
    /** Off where the content already carries the stroke: there is one per screen. */
    stroke: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(HeroColors.Top, HeroColors.Bottom)))
    ) {
        // One large stroke of the logo crossing the corner, faint enough to stay behind the words.
        Canvas(Modifier.matchParentSize()) {
            if (!stroke) return@Canvas
            val width = size.width * 0.42f
            brandStroke(Color(0xFF00D4B4).copy(alpha = 0.22f), size.width - width, 12.dp.toPx(), width)
        }
        TrazoTheme(dark = true) {
            CompositionLocalProvider(LocalContentColor provides HeroColors.Text) {
                Column(Modifier.fillMaxWidth().padding(20.dp), content = content)
            }
        }
    }
}

/** 0 to 1 once, each time [key] changes. It follows the system's animation scale, so it can be switched off there. */
@Composable
internal fun entrance(key: Any?, millis: Int = 900): Float {
    var value by remember(key) { mutableStateOf(0f) }
    LaunchedEffect(key) {
        Animatable(0f).animateTo(1f, tween(millis, easing = FastOutSlowInEasing)) { value = this.value }
    }
    return value
}

/** Bars of the period, small and without axis: the shape of the activity behind the headline figure. */
@Composable
internal fun Sparkline(values: List<Double>, modifier: Modifier = Modifier) {
    val grow = entrance(values)
    val top = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    Canvas(modifier) {
        if (values.isEmpty()) return@Canvas
        val slot = size.width / values.size
        values.forEachIndexed { i, v ->
            val height = ((v / top) * size.height * grow).toFloat().coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                if (v > 0) HeroColors.Accent else HeroColors.Soft.copy(alpha = 0.25f),
                Offset(slot * i + slot * 0.2f, size.height - height), Size(slot * 0.6f, height), CornerRadius(2.dp.toPx())
            )
        }
    }
}
