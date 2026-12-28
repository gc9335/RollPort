package studio.rollport.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val FloatingPillShape = RoundedCornerShape(12.dp)
private val FloatingPillScrim = Color(0x9C1B1A18)
private val FloatingPillRim = Color(0x30FFF9F0)
private val FloatingTextShadow = Shadow(color = Color(0x73000000), offset = Offset(0f, 1f), blurRadius = 4f)

private fun splitTwoLineDate(label: String): Pair<String, String> {
    val trimmed = label.trim()
    val yearSep = trimmed.indexOf('年')
    if (yearSep in 2..4 && yearSep < trimmed.lastIndex) {
        return trimmed.substring(0, yearSep) to trimmed.substring(yearSep + 1)
    }
    return "" to trimmed
}

@Stable
internal class EdgeRailState {
    var dragging by mutableStateOf(false)
    var dragFraction by mutableFloatStateOf(0f)
    var visible by mutableStateOf(false)
    var pulse by mutableIntStateOf(0)
}

@Composable
internal fun rememberEdgeRailState(): EdgeRailState = remember { EdgeRailState() }

/**
 * 挂在包住相册网格和浮签的公共父级容器上：
 * 仅监测最右窄带，轻点右侧照片、横向返回/翻页与双指缩放均完全不消费放行，
 * 消除独立上层兄弟节点拦截命中的死区；仅靠边短按住或竖拖时才认领消费并驱动日期跳转。
 */
@Composable
internal fun Modifier.albumEdgeRailGesture(
    enabled: Boolean,
    count: Int,
    state: EdgeRailState,
    topPad: Dp = 10.dp,
    bottomPad: Dp = 88.dp,
    onSeek: (Int) -> Unit
): Modifier {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestCount by rememberUpdatedState(count)
    val latestOnSeek by rememberUpdatedState(onSeek)
    return pointerInput(state) {
        val edgeWidthPx = 22.dp.toPx()
        val topOffsetPx = topPad.toPx()
        val bottomOffsetPx = bottomPad.toPx()
        val slop = viewConfiguration.touchSlop * 0.85f
        val holdActivationMs = 165L

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!latestEnabled || latestCount < 2) return@awaitEachGesture
            if (currentEvent.changes.count { it.pressed } > 1) return@awaitEachGesture
            if (down.position.x < size.width - edgeWidthPx) return@awaitEachGesture
            if (down.position.y < topOffsetPx || down.position.y > size.height - bottomOffsetPx) return@awaitEachGesture

            fun positionToFraction(y: Float): Float {
                val railH = (size.height - topOffsetPx - bottomOffsetPx).coerceAtLeast(1f)
                val innerPad = 22.dp.toPx().coerceAtMost(railH * 0.25f)
                val span = (railH - innerPad * 2f).coerceAtLeast(1f)
                return ((y - topOffsetPx - innerPad) / span).coerceIn(0f, 1f)
            }

            fun fractionToIndex(f: Float): Int {
                val maxIdx = (latestCount - 1).coerceAtLeast(0)
                return (f * maxIdx).roundToInt().coerceIn(0, maxIdx)
            }

            val pointerId = down.id
            var claimed = false
            var lastIdx = -1
            var currentY = down.position.y

            fun claimAt(y: Float) {
                claimed = true
                state.visible = true
                state.dragging = true
                state.pulse++
                val f = positionToFraction(y)
                state.dragFraction = f
                lastIdx = fractionToIndex(f)
                latestOnSeek(lastIdx)
            }

            try {
                while (!claimed) {
                    val elapsed = android.os.SystemClock.uptimeMillis() - down.uptimeMillis
                    val remaining = (holdActivationMs - elapsed).coerceAtLeast(1L)
                    val event = withTimeoutOrNull(remaining) {
                        awaitPointerEvent(PointerEventPass.Initial)
                    }
                    if (event == null) {
                        val stillDown = currentEvent.changes.singleOrNull { it.id == pointerId && it.pressed }
                        if (stillDown != null) {
                            stillDown.consume()
                            claimAt(currentY)
                        }
                        break
                    }
                    if (event.changes.count { it.pressed } > 1) return@awaitEachGesture
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: return@awaitEachGesture
                    if (!change.pressed) return@awaitEachGesture
                    currentY = change.position.y
                    val absX = abs(change.position.x - down.position.x)
                    val absY = abs(change.position.y - down.position.y)
                    if (absX > slop && absX >= absY) return@awaitEachGesture
                    if (absY > slop && absY > absX * 1.2f) {
                        change.consume()
                        claimAt(currentY)
                    }
                }

                if (!claimed) return@awaitEachGesture

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) break
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    change.consume()
                    val f = positionToFraction(change.position.y)
                    state.dragFraction = f
                    val idx = fractionToIndex(f)
                    if (idx != lastIdx) {
                        lastIdx = idx
                        latestOnSeek(idx)
                    }
                }
            } finally {
                if (claimed) {
                    state.dragging = false
                    state.pulse++
                }
            }
        }
    }
}

/**
 * 纯展示悬浮层 + 可见时可点的短窄两行轻盈浮签。
 * 右侧短滑块不挂任何 pointerInput，彻底避免上层兄弟阻断底层最右列照片点击。
 */
@Composable
internal fun AlbumDateRail(
    count: Int,
    current: Int,
    label: String,
    scrolling: Boolean,
    onSeek: (Int) -> Unit,
    onPickDate: () -> Unit,
    modifier: Modifier = Modifier,
    railState: EdgeRailState = rememberEdgeRailState()
) {
    if (count < 2) return

    val latestCount by rememberUpdatedState(count)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val density = LocalDensity.current

    var railHeightPx by remember { mutableIntStateOf(0) }
    var badgeHeightPx by remember { mutableIntStateOf(0) }

    val safeCurrent = current.coerceIn(0, count - 1)
    val externalFraction = safeCurrent / (count - 1).toFloat()

    // 普通滚动不激活时间条；如果倒计时中的旧浮签还在且用户开始普通滚动，及时收起不挡画面
    LaunchedEffect(scrolling) {
        if (scrolling && !railState.dragging && railState.visible) {
            railState.visible = false
        }
    }

    LaunchedEffect(railState.dragging, railState.visible, railState.pulse) {
        if (railState.dragging) {
            railState.visible = true
        } else if (railState.visible) {
            delay(1050L)
            railState.visible = false
        }
    }

    val reduceMotion = LocalReduceMotion.current
    val railAlphaState = animateFloatAsState(
        targetValue = if (railState.visible) 1f else 0f,
        animationSpec = tween(
            when {
                reduceMotion -> 0
                railState.visible -> 115
                else -> 200
            }
        ),
        label = "rail visibility"
    )
    // 不可见或拖拽中用 0ms，且不拆箱读在组合层，彻底避免正常滚动时跨日触发逐帧动画与重组
    val smoothFractionState = animateFloatAsState(
        targetValue = if (railState.dragging) railState.dragFraction else externalFraction,
        animationSpec = tween(if (railState.dragging || !railState.visible || reduceMotion) 0 else 80),
        label = "rail thumb position"
    )

    val insetPx = with(density) { 22.dp.toPx() }
    val (yearLine, dayLine) = remember(label) { splitTwoLineDate(label) }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopEnd
    ) {
        val badgeTouch = remember { MutableInteractionSource() }
        AnimatedVisibility(
            visible = railState.visible && label.isNotBlank(),
            enter = if (reduceMotion) fadeIn(tween(0)) else fadeIn(tween(115)) + scaleIn(tween(140), initialScale = 0.92f),
            exit = if (reduceMotion) fadeOut(tween(0)) else fadeOut(tween(190)) + scaleOut(tween(170), targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 15.dp)
                .offset {
                    val h = railHeightPx.toFloat()
                    val pad = insetPx.coerceAtMost(h * 0.25f)
                    val span = (h - pad * 2f).coerceAtLeast(0f)
                    val centerY = pad + span * (if (railState.dragging) railState.dragFraction else smoothFractionState.value)
                    val badgeH = badgeHeightPx.coerceAtLeast(1)
                    val maxTop = (railHeightPx - badgeH).coerceAtLeast(0)
                    val top = (centerY - badgeH / 2f).roundToInt().coerceIn(0, maxTop)
                    IntOffset(0, top)
                }
        ) {
            Column(
                modifier = Modifier
                    .onSizeChanged { badgeHeightPx = it.height }
                    .pressFeedback(badgeTouch)
                    .clip(FloatingPillShape)
                    .background(FloatingPillScrim, FloatingPillShape)
                    .border(0.6.dp, FloatingPillRim, FloatingPillShape)
                    .clickable(
                        interactionSource = badgeTouch,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            railState.visible = false
                            onPickDate()
                        }
                    )
                    .semantics {
                        contentDescription = "选择拍摄日期，$label"
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = safeCurrent.toFloat(),
                            range = 0f..(count - 1).toFloat(),
                            steps = (count - 2).coerceAtLeast(0)
                        )
                        setProgress { value ->
                            val maxIdx = (latestCount - 1).coerceAtLeast(0)
                            val target = value.roundToInt().coerceIn(0, maxIdx)
                            railState.visible = true
                            railState.pulse++
                            latestOnSeek(target)
                            true
                        }
                    }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (yearLine.isNotEmpty()) {
                    Text(
                        text = yearLine,
                        style = TextStyle(
                            color = RollPalette.OnDark.copy(alpha = 0.80f),
                            fontFamily = RollSans,
                            fontSize = 10.sp,
                            lineHeight = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            shadow = FloatingTextShadow
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
                Text(
                    text = dayLine,
                    style = TextStyle(
                        color = RollPalette.OnDark,
                        fontFamily = RollSans,
                        fontSize = 12.5.sp,
                        lineHeight = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        shadow = FloatingTextShadow
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }

        // 无 pointerInput 的纯绘制短滑块，绝不拦截底层最右列照片触摸
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(12.dp)
                .onSizeChanged { railHeightPx = it.height }
        ) {
            val railAlpha = railAlphaState.value
            if (railAlpha <= 0.01f) return@Canvas
            val h = size.height
            val pad = 22.dp.toPx().coerceAtMost(h * 0.25f)
            val trackTop = pad
            val trackBottom = (h - pad).coerceAtLeast(trackTop + 1f)
            val trackSpan = trackBottom - trackTop
            val cx = size.width - 4.dp.toPx()

            val frac = if (railState.dragging) railState.dragFraction else smoothFractionState.value
            val thumbY = trackTop + trackSpan * frac
            val thumbW = 4.dp.toPx()
            val thumbH = 26.dp.toPx()

            drawRoundRect(
                color = Color(0x55FFFFFF).copy(alpha = 0.55f * railAlpha),
                topLeft = Offset(cx - thumbW / 2f - 0.8.dp.toPx(), thumbY - thumbH / 2f - 0.8.dp.toPx()),
                size = Size(thumbW + 1.6.dp.toPx(), thumbH + 1.6.dp.toPx()),
                cornerRadius = CornerRadius(thumbW, thumbW),
                style = Stroke(width = 1.dp.toPx())
            )
            drawRoundRect(
                color = RollPalette.Accent.copy(alpha = 0.94f * railAlpha),
                topLeft = Offset(cx - thumbW / 2f, thumbY - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
            )
        }
    }
}
