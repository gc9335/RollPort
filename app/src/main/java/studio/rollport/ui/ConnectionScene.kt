package studio.rollport.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import studio.rollport.Link
import studio.rollport.ZBody
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private fun wave(fraction: Float): Float = sin(PI * fraction.coerceIn(0f, 1f)).toFloat()

/**
 * 底部连接模式图标反馈：仅在切换选中瞬间播放一次短促物理反馈，播完即停，消除后台无限空转卡顿。
 */
@Composable
internal fun LinkGlyph(link: Link, color: Color, active: Boolean, modifier: Modifier) {
    val reduceMotion = LocalReduceMotion.current
    val pulse = remember { Animatable(1f) }
    var wasActive by remember { mutableStateOf(active) }
    val blePath = remember { Path() }

    LaunchedEffect(active, reduceMotion) {
        val trigger = active && !wasActive && !reduceMotion
        wasActive = active
        if (trigger) {
            pulse.snapTo(0f)
            pulse.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        } else {
            pulse.snapTo(1f)
        }
    }

    Canvas(modifier) {
        val raw = pulse.value
        val animating = active && !reduceMotion && raw < 0.999f
        val p = if (animating) raw else -1f
        val dim = size.minDimension
        val center = this.center
        when (link) {
            Link.USB -> {
                val nudge = if (animating) {
                    dim * (0.11f * wave(raw * 2.2f) - 0.06f * wave((raw - 0.42f) * 2.1f))
                } else {
                    0f
                }
                val clickGlow = if (animating) wave((raw - 0.36f) * 2.4f) else 0f
                translate(top = nudge) {
                    plug(center, dim, color, clickGlow)
                }
            }
            Link.WIFI -> wifi(center, dim, color, p)
            Link.BLE -> bluetooth(center, dim, color, p, blePath)
        }
    }
}

/**
 * 保持机身绝对静止，仅在镜头镜片区域呈现克制的多层光学镀膜真实光感：
 * 首次进入、切换模式与手指横滑时触发单次/跟手扫光；仅连接进行中开启柔和光学呼吸，待机零空转。
 */
@Composable
internal fun ConnectionScene(
    link: Link,
    connecting: Boolean,
    title: String,
    onConnect: () -> Unit,
    drag: State<Float>,
    modifier: Modifier = Modifier,
    body: ZBody = ZBody.Z30
) {
    val reduceMotion = LocalReduceMotion.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val sweep = remember { Animatable(1f) }
    var entered by remember { mutableStateOf(false) }
    var previousLink by remember { mutableStateOf(link) }
    var previousBody by remember { mutableStateOf(body) }
    var direction by remember { mutableFloatStateOf(1f) }
    val z30LensPlane = remember {
        Path().apply { addOval(Rect(490f, 423f, 650f, 597f)) }
    }
    val genericLensPlane = remember {
        Path().apply { addOval(Rect(405f, 325f, 685f, 625f)) }
    }

    LaunchedEffect(link, body, connecting, pressed, reduceMotion) {
        val linkChanged = previousLink != link
        val bodyChanged = previousBody != body
        val firstEnter = !entered
        if (linkChanged) {
            direction = if (link.ordinal > previousLink.ordinal) 1f else -1f
        } else if (bodyChanged) {
            direction = if (body.ordinal >= previousBody.ordinal) 1f else -1f
        } else if (firstEnter) {
            direction = 1f
        }
        entered = true
        previousLink = link
        previousBody = body

        if (reduceMotion || connecting || pressed) {
            sweep.snapTo(1f)
            return@LaunchedEffect
        }

        when {
            linkChanged -> {
                sweep.snapTo(0f)
                sweep.animateTo(1f, tween(320, easing = LinearOutSlowInEasing))
            }
            bodyChanged -> {
                sweep.snapTo(0f)
                sweep.animateTo(1f, tween(360, easing = LinearOutSlowInEasing))
            }
            firstEnter -> {
                sweep.snapTo(0f)
                sweep.animateTo(1f, tween(440, delayMillis = 80, easing = LinearOutSlowInEasing))
            }
        }
    }

    // 仅连接中启用柔和低频镜片呼吸，待机与减弱动效彻底静止不空转
    val connectBreath: State<Float>? = if (connecting && !reduceMotion) {
        rememberInfiniteTransition(label = "lens breath").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "lens phase"
        )
    } else {
        null
    }

    val coatingPrimary = when (link) {
        Link.USB -> Color(0xFFFFC18A)
        Link.WIFI -> Color(0xFF8BE5D4)
        Link.BLE -> Color(0xFF96BEFF)
    }
    val coatingSecondary = when (link) {
        Link.USB -> Color(0xFF9AD4C8)
        Link.WIFI -> Color(0xFFAAB9FF)
        Link.BLE -> Color(0xFF9BE6D8)
    }

    Box(modifier.clickable(touch, indication = null, enabled = !connecting, role = Role.Button, onClick = onConnect)) {
        Crossfade(
            targetState = body,
            animationSpec = tween(if (reduceMotion) 0 else 180, easing = FastOutSlowInEasing),
            label = "camera body crossfade",
            modifier = Modifier.fillMaxSize()
        ) { currentBody ->
            Image(
                painterResource(currentBody.drawableRes()),
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        // 机身保持静止；Z 30 使用精确镜片与指示灯坐标，其余机型使用柔和居中镀膜光感避免错位出界。
        Canvas(Modifier.matchParentSize()) {
            if (reduceMotion || pressed) return@Canvas
            val p = sweep.value
            val finger = drag.value.coerceIn(-1f, 1f)
            val breathPhase = connectBreath?.value ?: -1f

            val glow: Float
            val travel: Float
            when {
                p < 0.999f -> {
                    glow = wave(p)
                    travel = direction * (p * 2f - 1f)
                }
                abs(finger) > 0.015f -> {
                    glow = abs(finger) * 0.48f
                    travel = -finger
                }
                breathPhase >= 0f -> {
                    glow = wave(breathPhase) * 0.38f
                    travel = (breathPhase * 2f - 1f) * 0.65f
                }
                else -> return@Canvas
            }
            if (glow < 0.004f) return@Canvas

            val scale = minOf(size.width / 1200f, size.height / 923f)

            translate((size.width - 1200f * scale) / 2f, (size.height - 923f * scale) / 2f) {
                scale(scale, scale, Offset.Zero) {
                    if (body == ZBody.Z30) {
                        val lensCenter = Offset(570f, 510f)
                        val primarySpot = lensCenter + Offset(travel * 98f, -18f + travel * 10f)
                        val innerSpot = lensCenter + Offset(-travel * 46f, 22f - travel * 8f)

                        clipPath(z30LensPlane) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        coatingPrimary.copy(alpha = 0.36f * glow),
                                        coatingPrimary.copy(alpha = 0f)
                                    ),
                                    center = primarySpot,
                                    radius = 98f
                                ),
                                topLeft = Offset(486f, 420f),
                                size = Size(168f, 180f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        coatingSecondary.copy(alpha = 0.24f * glow),
                                        coatingSecondary.copy(alpha = 0f)
                                    ),
                                    center = innerSpot,
                                    radius = 56f
                                ),
                                radius = 56f,
                                center = innerSpot
                            )
                            val band = Offset(26f, 14f)
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.44f * glow),
                                        Color.Transparent
                                    ),
                                    start = primarySpot - band,
                                    end = primarySpot + band
                                ),
                                topLeft = Offset(486f, 420f),
                                size = Size(168f, 180f)
                            )
                        }

                        val lamp = Offset(914f, 298f)
                        val lampGlow = glow * 0.72f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    coatingPrimary.copy(alpha = 0.56f * lampGlow),
                                    coatingPrimary.copy(alpha = 0f)
                                ),
                                center = lamp,
                                radius = 28f
                            ),
                            radius = 28f,
                            center = lamp
                        )
                        drawCircle(coatingPrimary.copy(alpha = 0.85f * lampGlow), 6.5f, lamp)
                        drawCircle(Color.White.copy(alpha = 0.88f * lampGlow), 3.0f, lamp)
                    } else {
                        val centerPt = Offset(545f, 475f)
                        val primarySpot = centerPt + Offset(travel * 105f, -16f + travel * 10f)
                        val softGlow = glow * 0.78f
                        clipPath(genericLensPlane) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        coatingPrimary.copy(alpha = 0.26f * softGlow),
                                        coatingPrimary.copy(alpha = 0f)
                                    ),
                                    center = primarySpot,
                                    radius = 135f
                                ),
                                topLeft = Offset(400f, 320f),
                                size = Size(290f, 310f)
                            )
                            val band = Offset(34f, 18f)
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.30f * softGlow),
                                        Color.Transparent
                                    ),
                                    start = primarySpot - band,
                                    end = primarySpot + band
                                ),
                                topLeft = Offset(400f, 320f),
                                size = Size(290f, 310f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.plug(center: Offset, s: Float, tint: Color, pulse: Float) {
    val stroke = Stroke(s * 0.074f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val top = center - Offset(0f, s * (0.39f - 0.07f * pulse))
    drawRoundRect(
        color = tint,
        topLeft = top - Offset(s * 0.146f, 0f),
        size = Size(s * 0.292f, s * (0.21f - 0.06f * pulse)),
        cornerRadius = CornerRadius(s * 0.045f),
        style = stroke
    )
    drawRoundRect(
        color = tint,
        topLeft = center - Offset(s * 0.24f, s * 0.18f),
        size = Size(s * 0.48f, s * 0.41f),
        cornerRadius = CornerRadius(s * 0.085f),
        style = stroke
    )
    drawLine(tint, center + Offset(0f, s * 0.23f), center + Offset(0f, s * 0.41f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.wifi(center: Offset, s: Float, tint: Color, phase: Float) {
    val anchor = center + Offset(0f, 0.321f * s)
    drawCircle(tint, s * 0.064f, anchor)
    for (i in 0..2) {
        val t = if (phase < 0f) 0f else wave((phase - i * 0.14f) * 1.55f)
        val r = s * (0.222f + i * 0.184f + t * 0.024f)
        val alpha = if (phase < 0f) 1f else 0.44f + 0.56f * t
        drawArc(
            color = tint.copy(alpha = tint.alpha * alpha),
            startAngle = 222f,
            sweepAngle = 96f,
            useCenter = false,
            topLeft = anchor - Offset(r, r),
            size = Size(r * 2, r * 2),
            style = Stroke(s * 0.075f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.bluetooth(center: Offset, s: Float, tint: Color, phase: Float, route: Path) {
    val w = s * (0.245f + if (phase < 0f) 0f else 0.045f * wave(phase * 1.5f))
    route.reset()
    route.moveTo(center.x - w, center.y - 0.20f * s)
    route.lineTo(center.x + w, center.y + 0.20f * s)
    route.lineTo(center.x, center.y + 0.40f * s)
    route.lineTo(center.x, center.y - 0.40f * s)
    route.lineTo(center.x + w, center.y - 0.20f * s)
    route.lineTo(center.x - w, center.y + 0.20f * s)
    drawPath(route, tint, style = Stroke(0.082f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (phase >= 0f) {
        val t = wave((phase - 0.12f) * 1.45f)
        if (t > 0.02f) {
            for (i in -1..1 step 2) {
                drawCircle(tint.copy(alpha = t * tint.alpha), s * 0.052f, center + Offset(i * s * 0.405f, 0f))
            }
        }
    }
}
