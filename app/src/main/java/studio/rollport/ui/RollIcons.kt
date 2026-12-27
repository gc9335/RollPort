package studio.rollport.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 统一 1.6dp 精密工业线描图标，不依赖 material-icons-extended。
 */
internal object RollIcons {

    @Composable
    fun Usb(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val stroke = Stroke(width = this.size.minDimension * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = this.size.width
            val h = this.size.height
            // 接头金属口
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.34f, h * 0.14f),
                size = Size(w * 0.32f, h * 0.22f),
                cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
                style = stroke
            )
            // 插头主体
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.24f, h * 0.36f),
                size = Size(w * 0.52f, h * 0.38f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = stroke
            )
            // 尾线
            drawLine(
                color = color,
                start = Offset(w * 0.50f, h * 0.74f),
                end = Offset(w * 0.50f, h * 0.90f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round
            )
        }
    }

    @Composable
    fun Wifi(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.09f
            val stroke = Stroke(width = sw, cap = StrokeCap.Round)
            val w = this.size.width
            val h = this.size.height

            drawArc(
                color = color,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.08f, h * 0.20f),
                size = Size(w * 0.84f, h * 0.84f),
                style = stroke
            )
            drawArc(
                color = color,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.24f, h * 0.38f),
                size = Size(w * 0.52f, h * 0.52f),
                style = stroke
            )
            drawCircle(
                color = color,
                radius = sw * 0.72f,
                center = Offset(w * 0.50f, h * 0.78f)
            )
        }
    }

    @Composable
    fun Bluetooth(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.085f
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.27f, h * 0.32f)
                lineTo(w * 0.73f, h * 0.68f)
                lineTo(w * 0.49f, h * 0.86f)
                lineTo(w * 0.49f, h * 0.14f)
                lineTo(w * 0.73f, h * 0.32f)
                lineTo(w * 0.27f, h * 0.68f)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    @Composable
    fun Terminal(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val w = this.size.width
            val h = this.size.height
            val chevron = Path().apply {
                moveTo(w * 0.20f, h * 0.28f)
                lineTo(w * 0.46f, h * 0.50f)
                lineTo(w * 0.20f, h * 0.72f)
            }
            drawPath(
                path = chevron,
                color = color,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawLine(
                color = color,
                start = Offset(w * 0.54f, h * 0.72f),
                end = Offset(w * 0.82f, h * 0.72f),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }

    @Composable
    fun Refresh(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.09f
            val w = this.size.width
            val h = this.size.height
            drawArc(
                color = color,
                startAngle = -55f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.64f),
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
            val arrow = Path().apply {
                moveTo(w * 0.64f, h * 0.14f)
                lineTo(w * 0.77f, h * 0.26f)
                lineTo(w * 0.61f, h * 0.34f)
            }
            drawPath(
                path = arrow,
                color = color,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    @Composable
    fun Download(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val w = this.size.width
            val h = this.size.height
            drawLine(
                color = color,
                start = Offset(w * 0.50f, h * 0.16f),
                end = Offset(w * 0.50f, h * 0.64f),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
            val arrow = Path().apply {
                moveTo(w * 0.30f, h * 0.46f)
                lineTo(w * 0.50f, h * 0.66f)
                lineTo(w * 0.70f, h * 0.46f)
            }
            drawPath(
                path = arrow,
                color = color,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            val tray = Path().apply {
                moveTo(w * 0.18f, h * 0.70f)
                lineTo(w * 0.18f, h * 0.82f)
                lineTo(w * 0.82f, h * 0.82f)
                lineTo(w * 0.82f, h * 0.70f)
            }
            drawPath(
                path = tray,
                color = color,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    @Composable
    fun Check(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.12f
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.20f, h * 0.52f)
                lineTo(w * 0.42f, h * 0.74f)
                lineTo(w * 0.82f, h * 0.28f)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }

    @Composable
    fun Close(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val w = this.size.width
            val h = this.size.height
            drawLine(color, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), sw, StrokeCap.Round)
        }
    }

    @Composable
    fun ChevronLeft(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.62f, h * 0.20f)
                lineTo(w * 0.32f, h * 0.50f)
                lineTo(w * 0.62f, h * 0.80f)
            }
            drawPath(path, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ChevronRight(color: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.38f, h * 0.20f)
                lineTo(w * 0.68f, h * 0.50f)
                lineTo(w * 0.38f, h * 0.80f)
            }
            drawPath(path, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun SelectGrid(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.09f
            val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = this.size.width
            val h = this.size.height
            val r = CornerRadius(w * 0.07f, w * 0.07f)
            drawRoundRect(color, Offset(w * 0.16f, h * 0.16f), Size(w * 0.28f, h * 0.28f), r, style = stroke)
            drawRoundRect(color, Offset(w * 0.56f, h * 0.16f), Size(w * 0.28f, h * 0.28f), r, style = stroke)
            drawRoundRect(color, Offset(w * 0.16f, h * 0.56f), Size(w * 0.28f, h * 0.28f), r, style = stroke)
            val check = Path().apply {
                moveTo(w * 0.56f, h * 0.70f)
                lineTo(w * 0.67f, h * 0.81f)
                lineTo(w * 0.86f, h * 0.58f)
            }
            drawPath(check, color, style = stroke)
        }
    }

    @Composable
    fun Disconnect(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val w = this.size.width
            val h = this.size.height
            drawArc(
                color = color,
                startAngle = -52f,
                sweepAngle = 284f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.22f),
                size = Size(w * 0.64f, h * 0.64f),
                style = Stroke(sw, cap = StrokeCap.Round)
            )
            drawLine(
                color = color,
                start = Offset(w * 0.50f, h * 0.14f),
                end = Offset(w * 0.50f, h * 0.48f),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }

    @Composable
    fun Copy(color: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
        Canvas(modifier = modifier.size(size)) {
            val sw = this.size.minDimension * 0.095f
            val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.32f, h * 0.30f),
                size = Size(w * 0.50f, h * 0.56f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = stroke
            )
            val back = Path().apply {
                moveTo(w * 0.64f, h * 0.30f)
                lineTo(w * 0.64f, h * 0.18f)
                lineTo(w * 0.20f, h * 0.18f)
                lineTo(w * 0.20f, h * 0.68f)
                lineTo(w * 0.32f, h * 0.68f)
            }
            drawPath(back, color, style = stroke)
        }
    }
}
