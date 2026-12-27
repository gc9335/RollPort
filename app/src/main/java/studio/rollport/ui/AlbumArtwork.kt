package studio.rollport.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private val PaperCardFront = Color(0xFFFFFEFC)
private val PaperCardMid = Color(0xFFFAF8F4)
private val PaperCardBack = Color(0xFFF3F0E9)
private val PaperEdge = Color(0xFFDFDAD0)
private val SoftContactShadow = Color(0x201A1916)
private val CardCastShadow = Color(0x181A1916)

private val SkyWarmTop = Color(0xFFF2E3D5)
private val SkyWarmBottom = Color(0xFFE7C7AE)
private val DuskRidgeFar = Color(0xFF8A857E)
private val DuskRidgeNear = Color(0xFF2B2A28)
private val QuietSkyTop = Color(0xFFEAE7DF)
private val QuietSkyBottom = Color(0xFFDCD7CC)
private val QuietRidge = Color(0xFFA9A49A)
private val CoolSkyTop = Color(0xFFE4EAE8)
private val CoolSkyBottom = Color(0xFFCDD6D2)
private val CoolRidge = Color(0xFF7D8582)

/**
 * 原创叠放相纸小插画，供相册加载与空态使用。
 * 仅在 loading = true 时开启动画，空状态完全静态且不占用任何动画调度。
 */
@Composable
internal fun AlbumArtwork(
    loading: Boolean,
    modifier: Modifier = Modifier
) {
    val phase: State<Float>? = if (loading) {
        rememberInfiniteTransition(label = "album artwork").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "develop cycle"
        )
    } else {
        null
    }

    val clipShape = remember { Path() }
    val ridgeA = remember { Path() }
    val ridgeB = remember { Path() }

    Canvas(modifier = modifier.size(164.dp, 116.dp)) {
        val w = size.width
        val h = size.height
        val t = phase?.value ?: -1f
        val pulse = if (t >= 0f) sin(t * 2.0 * PI).toFloat() else 0f
        val slidePulse = if (t >= 0f) sin(((t - 0.12f).coerceIn(0f, 0.72f) / 0.72f) * PI).toFloat() else 0f

        // 桌面柔和接触投影
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(SoftContactShadow, Color.Transparent),
                center = Offset(w * 0.50f, h * 0.87f),
                radius = w * 0.41f
            ),
            topLeft = Offset(w * 0.10f, h * 0.77f),
            size = Size(w * 0.80f, h * 0.20f)
        )

        val cardW = w * 0.44f
        val cardH = h * 0.67f
        val baseX = (w - cardW) * 0.50f
        val baseY = h * 0.15f

        // 1. 左后叠放相纸（暖沙静物剪影）
        val backShiftX = -w * 0.145f - w * 0.014f * slidePulse
        val backShiftY = h * 0.035f + h * 0.008f * pulse
        val backPivot = Offset(baseX + backShiftX + cardW * 0.5f, baseY + backShiftY + cardH * 0.5f)
        rotate(degrees = -12.5f - 1.6f * slidePulse, pivot = backPivot) {
            drawPrintCard(
                left = baseX + backShiftX,
                top = baseY + backShiftY,
                width = cardW,
                height = cardH,
                paperColor = PaperCardBack,
                photoTop = QuietSkyTop,
                photoBottom = QuietSkyBottom,
                farRidge = QuietRidge.copy(alpha = 0.65f),
                nearRidge = QuietRidge,
                sunAlpha = 0f,
                developSweep = -1f,
                clipPath = clipShape,
                ridgePathA = ridgeA,
                ridgePathB = ridgeB
            )
        }

        // 2. 右后叠放相纸（加载时轻快向外推片呼吸）
        val midShiftX = w * 0.145f + w * 0.042f * slidePulse
        val midShiftY = h * 0.025f - h * 0.012f * slidePulse
        val midPivot = Offset(baseX + midShiftX + cardW * 0.5f, baseY + midShiftY + cardH * 0.5f)
        rotate(degrees = 10.5f + 2.8f * slidePulse, pivot = midPivot) {
            drawPrintCard(
                left = baseX + midShiftX,
                top = baseY + midShiftY,
                width = cardW,
                height = cardH,
                paperColor = PaperCardMid,
                photoTop = CoolSkyTop,
                photoBottom = CoolSkyBottom,
                farRidge = CoolRidge.copy(alpha = 0.55f),
                nearRidge = CoolRidge,
                sunAlpha = 0f,
                developSweep = -1f,
                clipPath = clipShape,
                ridgePathA = ridgeA,
                ridgePathB = ridgeB
            )
        }

        // 3. 正面主冲印相纸（暖橙日落远山；加载时轻快暗房显影光扫过）
        val frontShiftY = -h * 0.015f * slidePulse
        val frontPivot = Offset(baseX + cardW * 0.5f, baseY + frontShiftY + cardH * 0.5f)
        val developProgress = if (t >= 0f) t else -1f
        rotate(degrees = -1.6f + 0.9f * pulse, pivot = frontPivot) {
            drawPrintCard(
                left = baseX,
                top = baseY + frontShiftY,
                width = cardW,
                height = cardH,
                paperColor = PaperCardFront,
                photoTop = if (loading) SkyWarmTop else QuietSkyTop,
                photoBottom = if (loading) SkyWarmBottom else QuietSkyBottom,
                farRidge = if (loading) DuskRidgeFar else QuietRidge.copy(alpha = 0.72f),
                nearRidge = if (loading) DuskRidgeNear else DuskRidgeFar,
                sunAlpha = if (loading) 0.92f else 0.55f,
                developSweep = developProgress,
                clipPath = clipShape,
                ridgePathA = ridgeA,
                ridgePathB = ridgeB
            )
        }
    }
}

private fun DrawScope.drawPrintCard(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    paperColor: Color,
    photoTop: Color,
    photoBottom: Color,
    farRidge: Color,
    nearRidge: Color,
    sunAlpha: Float,
    developSweep: Float,
    clipPath: Path,
    ridgePathA: Path,
    ridgePathB: Path
) {
    val cardRadius = CornerRadius(width * 0.085f, width * 0.085f)

    // 相纸下方柔和落影
    drawRoundRect(
        color = CardCastShadow,
        topLeft = Offset(left + width * 0.018f, top + height * 0.040f),
        size = Size(width, height),
        cornerRadius = cardRadius
    )

    // 相纸本体与极细边缘线
    drawRoundRect(
        color = paperColor,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = cardRadius
    )
    drawRoundRect(
        color = PaperEdge,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = cardRadius,
        style = Stroke(width = 0.75.dp.toPx())
    )

    // 相纸内画面区域（底部留宽白边，呼应归片相框比例）
    val pad = width * 0.088f
    val photoLeft = left + pad
    val photoTopY = top + pad
    val photoW = width - pad * 2f
    val photoH = height * 0.69f
    val innerRadius = width * 0.042f

    clipPath.reset()
    clipPath.addRoundRect(
        RoundRect(
            rect = Rect(photoLeft, photoTopY, photoLeft + photoW, photoTopY + photoH),
            cornerRadius = CornerRadius(innerRadius, innerRadius)
        )
    )

    clipPath(clipPath) {
        // 天空柔光底色
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(photoTop, photoBottom),
                startY = photoTopY,
                endY = photoTopY + photoH
            ),
            topLeft = Offset(photoLeft, photoTopY),
            size = Size(photoW, photoH)
        )

        // 暖橙落日圆点
        if (sunAlpha > 0f) {
            val sunCenter = Offset(photoLeft + photoW * 0.71f, photoTopY + photoH * 0.34f)
            val sunRadius = photoW * 0.105f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        RollPalette.Accent.copy(alpha = 0.28f * sunAlpha),
                        Color.Transparent
                    ),
                    center = sunCenter,
                    radius = sunRadius * 2.4f
                ),
                radius = sunRadius * 2.4f,
                center = sunCenter
            )
            drawCircle(
                color = RollPalette.Accent.copy(alpha = sunAlpha),
                radius = sunRadius,
                center = sunCenter
            )
        }

        // 远山剪影
        ridgePathA.reset()
        ridgePathA.moveTo(photoLeft, photoTopY + photoH)
        ridgePathA.lineTo(photoLeft, photoTopY + photoH * 0.66f)
        ridgePathA.quadraticBezierTo(
            photoLeft + photoW * 0.28f, photoTopY + photoH * 0.45f,
            photoLeft + photoW * 0.56f, photoTopY + photoH * 0.62f
        )
        ridgePathA.quadraticBezierTo(
            photoLeft + photoW * 0.78f, photoTopY + photoH * 0.52f,
            photoLeft + photoW, photoTopY + photoH * 0.64f
        )
        ridgePathA.lineTo(photoLeft + photoW, photoTopY + photoH)
        ridgePathA.close()
        drawPath(ridgePathA, color = farRidge)

        // 近山前景剪影
        ridgePathB.reset()
        ridgePathB.moveTo(photoLeft, photoTopY + photoH)
        ridgePathB.lineTo(photoLeft, photoTopY + photoH * 0.78f)
        ridgePathB.quadraticBezierTo(
            photoLeft + photoW * 0.24f, photoTopY + photoH * 0.64f,
            photoLeft + photoW * 0.48f, photoTopY + photoH * 0.77f
        )
        ridgePathB.quadraticBezierTo(
            photoLeft + photoW * 0.76f, photoTopY + photoH * 0.65f,
            photoLeft + photoW, photoTopY + photoH * 0.74f
        )
        ridgePathB.lineTo(photoLeft + photoW, photoTopY + photoH)
        ridgePathB.close()
        drawPath(ridgePathB, color = nearRidge)

        // 暗房显影轻扫光（仅在 loading 态运行，斜向掠过主画框）
        if (developSweep in 0f..1f) {
            val sweepX = photoLeft - photoW * 0.55f + (photoW * 2.1f) * developSweep
            val bandW = photoW * 0.55f
            translate(left = 0f, top = 0f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.42f),
                            Color.Transparent
                        ),
                        start = Offset(sweepX, photoTopY),
                        end = Offset(sweepX + bandW, photoTopY + photoH * 0.45f)
                    ),
                    topLeft = Offset(photoLeft, photoTopY),
                    size = Size(photoW, photoH)
                )
            }
        }
    }

    // 相纸底边极简暗压印记细线
    val footerY = top + height * 0.895f
    drawLine(
        color = PaperEdge.copy(alpha = 0.9f),
        start = Offset(left + width * 0.34f, footerY),
        end = Offset(left + width * 0.66f, footerY),
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round
    )
}
