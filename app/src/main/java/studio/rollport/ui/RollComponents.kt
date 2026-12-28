package studio.rollport.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.rollport.Progress
import kotlin.math.PI
import kotlin.math.sin

/**
 * 统一完成勾选动效：单次沿对勾轨迹一笔顺滑勾勒，全程在 Canvas draw 与 graphicsLayer 阶段更新，播完即停零空转。
 */
@Composable
internal fun AnimatedCheckMark(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 15.dp
) {
    val progress = remember { Animatable(0f) }
    val path = remember { Path() }
    LaunchedEffect(Unit) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(245, easing = FastOutSlowInEasing))
    }

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val p = progress.value
                val pop = if (p > 0.72f) {
                    1f + 0.11f * sin(((p - 0.72f) / 0.28f) * PI).toFloat()
                } else {
                    1f
                }
                scaleX = pop
                scaleY = pop
            }
    ) {
        val p = progress.value.coerceIn(0f, 1f)
        if (p <= 0.01f) return@Canvas
        val w = this.size.width
        val h = this.size.height
        val sw = this.size.minDimension * 0.125f

        val startX = w * 0.20f
        val startY = h * 0.52f
        val midX = w * 0.42f
        val midY = h * 0.74f
        val endX = w * 0.82f
        val endY = h * 0.28f

        path.reset()
        path.moveTo(startX, startY)
        if (p <= 0.36f) {
            val f = p / 0.36f
            path.lineTo(startX + (midX - startX) * f, startY + (midY - startY) * f)
        } else {
            val f = ((p - 0.36f) / 0.64f).coerceIn(0f, 1f)
            path.lineTo(midX, midY)
            path.lineTo(midX + (endX - midX) * f, midY + (endY - midY) * f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun RollCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    active: Boolean = false,
    showDot: Boolean = false,
    content: @Composable () -> Unit
) {
    val touch = remember { MutableInteractionSource() }
    val bg = when {
        active -> RollPalette.Ink
        else -> RollPalette.Surface
    }
    val borderColor = if (active) RollPalette.Ink else RollPalette.Border
    Box(
        modifier = modifier
            .size(size)
            .pressFeedback(touch)
            .alpha(if (enabled) 1f else 0.42f)
            .shadow(
                elevation = if (active) 4.dp else 6.dp,
                shape = CircleShape,
                ambientColor = Color(0x16000000),
                spotColor = Color(0x1A000000)
            )
            .clip(CircleShape)
            .background(bg)
            .border(width = 0.8.dp, color = borderColor, shape = CircleShape)
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
        AnimatedVisibility(showDot, modifier = Modifier.align(Alignment.TopEnd), enter = checkEnter, exit = checkExit) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, end = 8.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(RollPalette.Accent)
            )
        }
    }
}

@Composable
internal fun RollPrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = RollPalette.Ink,
    contentColor: Color = RollPalette.OnDark,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val touch = remember { MutableInteractionSource() }
    val fill by animateColorAsState(
        if (enabled || loading) containerColor else containerColor.copy(alpha = 0.45f),
        tween(240), label = "action tint"
    )
    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier
            .pressFeedback(touch)
            .height(52.dp)
            .widthIn(min = 176.dp),
        shape = RoundedCornerShape(26.dp),
        interactionSource = touch,
        color = fill,
        contentColor = contentColor,
        shadowElevation = if (enabled) 6.dp else 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp).graphicsLayer(),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
                Spacer(modifier = Modifier.width(10.dp))
            } else if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(9.dp))
            }
            AnimatedContent(
                targetState = text,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    (slideInVertically(tween(190)) { it / 2 } + fadeIn(tween(155, 45)))
                        .togetherWith(slideOutVertically(tween(120)) { -it / 2 } + fadeOut(tween(100)))
                },
                label = "action text"
            ) { title ->
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = RollSans,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The same progress animation is shared by the grid and the photo viewer.
 * Byte updates keep one surface alive. Only a change of phase moves it. */
@Composable
internal fun RollFeedback(
    progress: Progress?,
    message: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    belowPhoto: Boolean = false
) {
    AnimatedContent(
        targetState = progress to message.takeUnless { it.isSaveNotice() }.orEmpty(),
        contentKey = { (job, text) -> if (job != null) 1 else if (text.isNotBlank()) 2 else 0 },
        transitionSpec = {
            (slideInVertically(tween(240)) { if (belowPhoto) it / 3 else -it / 3 } + fadeIn(tween(170, 55)))
                .togetherWith(fadeOut(tween(120)))
        },
        contentAlignment = Alignment.Center,
        modifier = modifier,
        label = "transfer feedback"
    ) { (job, text) ->
        val inset = if (belowPhoto) Modifier.padding(top = 10.dp) else Modifier.padding(bottom = 10.dp)
        if (job != null) {
            RollTransferStrip(job, onCancel, inset)
        } else if (text.isNotBlank()) {
            RollMessageBanner(text, isError = text.startsWith("已完成 ") || text.startsWith("导出失败"), modifier = inset)
        } else {
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun RollTransferStrip(
    progress: Progress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fraction = when {
        progress.totalBytes > 0L -> (progress.bytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
        progress.total > 0 -> (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val countText = if (progress.total > 0) {
        val currentIdx = (progress.completed + 1).coerceAtMost(progress.total)
        "$currentIdx/${progress.total}"
    } else {
        ""
    }
    val bytesText = if (progress.totalBytes > 0L) {
        "${formatBytes(progress.bytes)} / ${formatBytes(progress.totalBytes)}"
    } else if (progress.bytes > 0L) {
        formatBytes(progress.bytes)
    } else {
        ""
    }

    val displayed = animateFloatAsState(fraction, tween(105), label = "bytes received")
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = RollPalette.Surface,
        border = BorderStroke(0.8.dp, RollPalette.Border),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(RollPalette.Accent)
                )
                Text(
                    text = progress.current.ifBlank { "正在保存原图" },
                    modifier = Modifier.weight(1f),
                    color = RollPalette.Ink,
                    fontSize = 13.sp,
                    fontFamily = RollSans,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (countText.isNotEmpty()) {
                    Text(
                        text = countText,
                        color = RollPalette.InkSecondary,
                        fontSize = 12.sp,
                        fontFamily = RollSans
                    )
                }
                Text(
                    text = formatMbps(progress.mbps),
                    color = RollPalette.Accent,
                    fontSize = 12.sp,
                    fontFamily = RollSans,
                    fontWeight = FontWeight.SemiBold
                )
                val cancelTouch = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .pressFeedback(cancelTouch)
                        .clip(RoundedCornerShape(12.dp))
                        .background(RollPalette.SurfaceSubtle)
                        .clickable(cancelTouch, indication = null, role = Role.Button, onClick = onCancel)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "取消",
                        color = RollPalette.Ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.5.dp)
                    .graphicsLayer()
                    .clip(CircleShape)
                    .background(RollPalette.SurfaceSubtle)
                    .drawBehind {
                        val barW = size.width * displayed.value
                        if (barW > 0f) {
                            drawRect(RollPalette.Accent, size = Size(barW, size.height))
                            val tipW = minOf(barW, 24.dp.toPx())
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, Color(0x66FFE1C7)),
                                    startX = barW - tipW,
                                    endX = barW
                                ),
                                topLeft = Offset(barW - tipW, 0f),
                                size = Size(tipW, size.height)
                            )
                        }
                    }
            )

            if (bytesText.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = bytesText,
                        color = RollPalette.InkMuted,
                        fontSize = 11.sp,
                        fontFamily = RollSans
                    )
                    Text(
                        text = "${(fraction * 100).toInt()}%",
                        color = RollPalette.InkMuted,
                        fontSize = 11.sp,
                        fontFamily = RollSans
                    )
                }
            }
        }
    }
}

private fun String.isSaveNotice() = startsWith("已保存") || startsWith("已在相册") || startsWith("已另存")

@Composable
internal fun SaveNotice(message: String, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = message.takeIf { it.isSaveNotice() }.orEmpty(),
        modifier = modifier,
        contentAlignment = Alignment.Center,
        transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.74f, stiffness = 460f)) { it / 2 } +
                scaleIn(spring(dampingRatio = 0.74f, stiffness = 460f), initialScale = 0.92f) +
                fadeIn(tween(145)))
                .togetherWith(fadeOut(tween(140)))
        },
        label = "saved notice"
    ) { notice ->
        if (notice.isNotEmpty()) {
            val sheen = remember(notice) { Animatable(0f) }
            LaunchedEffect(notice) {
                sheen.snapTo(0f)
                sheen.animateTo(1f, tween(420, delayMillis = 60, easing = FastOutSlowInEasing))
            }
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(RollPalette.Ink.copy(alpha = 0.94f), CircleShape)
                    .drawWithContent {
                        drawContent()
                        val s = sheen.value
                        if (s > 0f && s < 1f) {
                            val bandW = size.width * 0.36f
                            val startX = -bandW + (size.width + bandW * 2f) * s
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, Color(0x28FFF6EB), Color.Transparent),
                                    startX = startX,
                                    endX = startX + bandW
                                )
                            )
                        }
                    }
                    .padding(start = 10.dp, end = 17.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(21.dp)
                        .clip(CircleShape)
                        .background(RollPalette.Ready),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedCheckMark(color = RollPalette.OnDark, size = 13.dp)
                }
                Text(
                    text = notice,
                    color = RollPalette.OnDark,
                    fontFamily = RollSans,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun RollMessageBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    if (message.isBlank()) return
    val saved = message.isSaveNotice()
    val bg = when {
        isError -> RollPalette.ErrorSoft
        saved -> RollPalette.AccentSoft
        else -> RollPalette.SurfaceSubtle
    }
    val fg = when {
        isError -> RollPalette.Error
        saved -> RollPalette.Accent
        else -> RollPalette.InkSecondary
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (saved) AnimatedCheckMark(color = fg, size = 14.dp)
        else Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (isError) RollPalette.Error else RollPalette.InkMuted)
        )
        Text(
            text = message,
            color = fg,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
