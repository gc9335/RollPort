package studio.rollport.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val LocalBurstView = compositionLocalOf<studio.rollport.BurstView?> { null }
internal val LocalBurstToggle = compositionLocalOf<(Long) -> Unit> { {} }

private val BurstFoldedBg = Color(0xB8191918)
private val BurstExpandedBg = Color(0xCC191918)
private val BurstFoldedBorder = Color(0x29FFFFFF)

private class BurstBadgeMotion(initialExpanded: Boolean) {
    var lastExpanded = initialExpanded
    var progress by mutableFloatStateOf(if (initialExpanded) 1f else 0f)
    var animating by mutableStateOf(false)
}

@Composable
internal fun BurstBadge(
    shotId: Long,
    count: Int,
    folded: Boolean,
    selectionMode: Boolean,
    compact: Boolean,
    tiny: Boolean,
    pad: Dp,
    reduceMotion: Boolean,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showCollapse = !folded && !selectionMode
    val motion = remember(shotId) { BurstBadgeMotion(showCollapse) }
    val stateChanged = motion.lastExpanded != showCollapse
    if (reduceMotion && (stateChanged || motion.animating)) {
        SideEffect {
            motion.lastExpanded = showCollapse
            motion.progress = if (showCollapse) 1f else 0f
            motion.animating = false
        }
    }
    if (!reduceMotion && (stateChanged || motion.animating)) {
        LaunchedEffect(shotId, showCollapse) {
            motion.animating = true
            motion.lastExpanded = showCollapse
            val target = if (showCollapse) 1f else 0f
            val start = motion.progress.coerceIn(0f, 1f)
            if (start != target) {
                animate(
                    initialValue = start,
                    targetValue = target,
                    animationSpec = tween(durationMillis = 160)
                ) { v, _ ->
                    motion.progress = v
                }
            }
            motion.progress = target
            motion.animating = false
        }
    }

    val iconSize = when {
        tiny -> 8.dp
        compact -> 9.dp
        else -> 11.dp
    }
    val showCount = !tiny || !showCollapse
    val hPad = when {
        tiny -> 3.5.dp
        compact -> 4.5.dp
        else -> 6.dp
    }
    val vPad = when {
        tiny -> if (showCount) 1.5.dp else 2.dp
        compact -> 2.dp
        else -> 3.dp
    }
    val gap = when {
        tiny -> 1.5.dp
        compact -> 2.5.dp
        else -> 3.5.dp
    }
    val touchExtra = when {
        tiny -> 2.dp
        compact -> 3.dp
        else -> 5.dp
    }
    val containerModifier = if (showCollapse) {
        val interactionSource = remember { MutableInteractionSource() }
        modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "收起连拍",
                onClick = onCollapse
            )
            .semantics { contentDescription = "收起连拍，共 ${count} 张" }
            .padding(start = pad, bottom = pad, top = touchExtra, end = touchExtra)
    } else {
        modifier
            .padding(pad)
            .clearAndSetSemantics { contentDescription = "连拍，共 ${count} 张" }
    }

    val path = remember { Path() }
    val expandedBorderColor = RollPalette.Accent.copy(alpha = 0.88f)
    val baseBorderDp = 0.6.dp
    val expandedBorderDp = if (tiny) 0.85.dp else 1.dp

    Box(containerModifier) {
        Row(
            modifier = Modifier
                .drawBehind {
                    val p = (if (reduceMotion) (if (showCollapse) 1f else 0f) else motion.progress)
                        .coerceIn(0f, 1f)
                    val radius = size.height * 0.5f
                    drawRoundRect(
                        color = lerp(BurstFoldedBg, BurstExpandedBg, p),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                    val borderPx = baseBorderDp.toPx() + (expandedBorderDp - baseBorderDp).toPx() * p
                    if (size.width > borderPx && size.height > borderPx) {
                        val half = borderPx * 0.5f
                        val innerR = (radius - half).coerceAtLeast(0f)
                        drawRoundRect(
                            color = lerp(BurstFoldedBorder, expandedBorderColor, p),
                            topLeft = Offset(half, half),
                            size = Size(size.width - borderPx, size.height - borderPx),
                            cornerRadius = CornerRadius(innerR, innerR),
                            style = Stroke(borderPx)
                        )
                    }
                }
                .padding(horizontal = hPad, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            Canvas(Modifier.size(iconSize)) {
                val p = (if (reduceMotion) (if (showCollapse) 1f else 0f) else motion.progress)
                    .coerceIn(0f, 1f)
                val stackAlpha = (1f - p * 1.45f).coerceIn(0f, 1f)
                if (stackAlpha > 0.01f) {
                    drawBurstStackIcon(path, stackAlpha, foldShift = p)
                }
                val collapseAlpha = ((p - 0.28f) / 0.72f).coerceIn(0f, 1f)
                if (collapseAlpha > 0.01f) {
                    drawBurstCollapseIcon(path, collapseAlpha, slideShift = 1f - collapseAlpha)
                }
            }
            if (showCount) {
                Text(
                    text = count.toString(),
                    modifier = Modifier.clearAndSetSemantics {},
                    fontSize = when {
                        tiny -> 8.sp
                        compact -> 9.sp
                        else -> 10.sp
                    },
                    lineHeight = when {
                        tiny -> 9.sp
                        compact -> 10.sp
                        else -> 12.sp
                    },
                    maxLines = 1,
                    softWrap = false,
                    color = RollPalette.OnDark,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun DrawScope.drawBurstStackIcon(path: Path, alpha: Float, foldShift: Float) {
    val w = size.minDimension
    val frontCorner = w * 0.13f
    drawRoundRect(
        color = RollPalette.OnDark,
        topLeft = Offset(w * 0.08f, w * 0.28f),
        size = Size(w * 0.62f, w * 0.62f),
        cornerRadius = CornerRadius(frontCorner, frontCorner),
        alpha = alpha
    )
    val dx = w * 0.08f * foldShift
    val cornerR = w * 0.12f
    val strokeW = (w * 0.125f).coerceAtLeast(1.dp.toPx())
    path.reset()
    path.moveTo(w * 0.30f - dx, w * 0.12f + dx)
    path.lineTo(w * 0.88f - cornerR - dx, w * 0.12f + dx)
    path.quadraticBezierTo(
        w * 0.88f - dx, w * 0.12f + dx,
        w * 0.88f - dx, w * 0.12f + cornerR + dx
    )
    path.lineTo(w * 0.88f - dx, w * 0.70f + dx)
    drawPath(
        path = path,
        color = RollPalette.OnDark,
        alpha = 0.82f * alpha,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawBurstCollapseIcon(path: Path, alpha: Float, slideShift: Float) {
    val w = size.minDimension
    val strokeW = (w * 0.145f).coerceAtLeast(1.1.dp.toPx())
    val barX = w * 0.18f
    drawLine(
        color = RollPalette.OnDark,
        start = Offset(barX, w * 0.22f),
        end = Offset(barX, w * 0.78f),
        strokeWidth = strokeW,
        cap = StrokeCap.Round,
        alpha = alpha
    )
    val sx = w * 0.10f * slideShift
    path.reset()
    path.moveTo(w * 0.80f + sx, w * 0.22f)
    path.lineTo(w * 0.44f + sx, w * 0.50f)
    path.lineTo(w * 0.80f + sx, w * 0.78f)
    drawPath(
        path = path,
        color = RollPalette.OnDark,
        alpha = alpha,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
