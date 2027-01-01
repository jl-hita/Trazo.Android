package com.trazo.android.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The stroke under the "T" of the logo, with its own proportions (trazo-logo-*.svg). */
private val strokePath: Path by lazy {
    Path().apply {
        moveTo(-14.34f, -165.6f)
        cubicTo(37.01f, -174.96f, 97.69f, -182.88f, 153.71f, -201.6f)
        cubicTo(102.36f, -168.48f, 41.68f, -158.4f, -14.34f, -162f)
        close()
    }
}
private const val STROKE_LEFT = -14.34f
private const val STROKE_TOP = -201.6f
private const val STROKE_WIDTH = 168.05f
private const val STROKE_HEIGHT = 43.2f

/** Draws the brand stroke filling [width] from the point ([x], [y]). */
fun DrawScope.brandStroke(color: Color, x: Float, y: Float, width: Float) {
    val factor = width / STROKE_WIDTH
    translate(x, y) {
        scale(factor, factor, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            translate(-STROKE_LEFT, -STROKE_TOP) { drawPath(strokePath, color) }
        }
    }
}

/** The signature of the brand: the teal stroke under the one title that matters on a screen. Decoration only. */
@Composable
fun TrazoStroke(modifier: Modifier = Modifier, width: Dp = 72.dp) {
    val color = TrazoPalette.Accent
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.width(width).height(width * (STROKE_HEIGHT / STROKE_WIDTH))) {
        if (mirrored) scale(-1f, 1f) { brandStroke(color, 0f, 0f, size.width) }
        else brandStroke(color, 0f, 0f, size.width)
    }
}
