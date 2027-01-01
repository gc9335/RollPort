package studio.rollport.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

@Composable
internal fun ShareButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val buttonSize = if (compact) 40.dp else 44.dp
    val glyphSize = if (compact) 16.dp else 18.dp
    RollCircleIconButton(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = "分享" },
        size = buttonSize,
        enabled = enabled
    ) {
        ShareGlyph(
            color = RollPalette.Ink,
            size = glyphSize
        )
    }
}

@Composable
private fun ShareGlyph(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val d = this.size.minDimension
        val strokeWidth = d * 0.095f
        val nodeRadius = d * 0.135f

        val left = Offset(w * 0.26f, h * 0.50f)
        val topRight = Offset(w * 0.74f, h * 0.23f)
        val bottomRight = Offset(w * 0.74f, h * 0.77f)

        fun drawLink(from: Offset, to: Offset) {
            val dx = to.x - from.x
            val dy = to.y - from.y
            val dist = hypot(dx, dy)
            if (dist <= nodeRadius * 2f) return
            val ux = dx / dist
            val uy = dy / dist
            drawLine(
                color = color,
                start = Offset(from.x + ux * nodeRadius, from.y + uy * nodeRadius),
                end = Offset(to.x - ux * nodeRadius, to.y - uy * nodeRadius),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }

        drawLink(left, topRight)
        drawLink(left, bottomRight)

        val ring = Stroke(width = strokeWidth)
        drawCircle(color = color, radius = nodeRadius, center = left, style = ring)
        drawCircle(color = color, radius = nodeRadius, center = topRight, style = ring)
        drawCircle(color = color, radius = nodeRadius, center = bottomRight, style = ring)
    }
}
