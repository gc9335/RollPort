package studio.rollport.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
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
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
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
    belowPhoto: Boolean = false,
    retryCount: Int = 0,
    onRetry: () -> Unit = {},
    onDismissRetry: () -> Unit = {}
) {
    val reduceMotion = LocalReduceMotion.current
    val notice = message.takeUnless { it.isSaveNotice() }.orEmpty()
    AnimatedContent(
        targetState = Triple(progress, retryCount, notice),
        contentKey = { (job, retries, text) ->
            when {
                job != null -> 1
                retries > 0 -> 2
                text.isNotBlank() -> 3
                else -> 0
            }
        },
        transitionSpec = {
            if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
            else (slideInVertically(tween(240)) { if (belowPhoto) it / 3 else -it / 3 } + fadeIn(tween(170, 55)))
                .togetherWith(fadeOut(tween(120)))
        },
        contentAlignment = Alignment.Center,
        modifier = modifier,
        label = "transfer feedback"
    ) { (job, retries, text) ->
        val inset = if (belowPhoto) Modifier.padding(top = 10.dp) else Modifier.padding(bottom = 10.dp)
        when {
            job != null -> RollTransferStrip(job, onCancel, inset)
            retries > 0 -> RollRetryStrip(retries, text, onRetry, onDismissRetry, inset)
            text.isNotBlank() -> RollMessageBanner(text, isError = text.startsWith("已完成 ") || text.startsWith("导出失败") || text.startsWith("分享失败"), modifier = inset)
            else -> Spacer(Modifier.height(0.dp))
        }
    }
}

private val TabularNumStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
private fun RollTransferStrip(
    progress: Progress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val sharing = progress.sharing
    val writing = !sharing &&
        progress.totalBytes > 0L &&
        progress.bytes >= progress.totalBytes &&
        progress.total > 0 &&
        progress.completed < progress.total
    val rawFraction = when {
        progress.totalBytes > 0L -> (progress.bytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
        progress.total > 0 -> (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val fraction = if (progress.totalBytes > 0L && progress.total > 0 && progress.completed < progress.total) {
        rawFraction * 0.94f
    } else {
        rawFraction
    }
    val titleText = when {
        sharing -> "准备分享"
        writing -> "正在写入"
        else -> progress.current.ifBlank { "正在保存原图" }
    }
    val countText = if (progress.total > 0) "${progress.completed.coerceIn(0, progress.total)}/${progress.total}" else ""
    val speedText = if (!sharing && !writing && progress.mbps.isFinite() && progress.mbps >= 0.05) {
        String.format(java.util.Locale.US, "%.1f MB/s", progress.mbps)
    } else {
        ""
    }
    val etaText = if (!sharing && !writing) {
        studio.rollport.remainingSeconds(progress.bytes, progress.totalBytes, progress.mbps)
            ?.takeIf { it > 0L }
            ?.let(::formatRemaining)
            ?.takeIf { it.isNotEmpty() }
    } else {
        null
    }
    val bytesText = if (sharing) {
        ""
    } else {
        when {
            progress.totalBytes > 0L -> "${formatBytes(progress.bytes.coerceAtMost(progress.totalBytes))} / ${formatBytes(progress.totalBytes)}"
            progress.bytes > 0L -> formatBytes(progress.bytes)
            else -> ""
        }
    }
    val displayed = animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (reduceMotion) snap() else tween(105),
        label = "bytes received"
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = RollPalette.Surface,
        border = BorderStroke(0.8.dp, RollPalette.Border),
        shadowElevation = 2.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(RollPalette.Accent))
                Text(
                    text = titleText,
                    modifier = Modifier.weight(1f),
                    color = RollPalette.Ink, fontSize = 13.sp, fontFamily = RollSans,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (countText.isNotEmpty()) {
                    Text(
                        text = countText,
                        color = RollPalette.InkSecondary,
                        fontSize = 12.sp,
                        fontFamily = RollSans,
                        style = TabularNumStyle,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.End
                    )
                }
                val cancelTouch = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp)
                        .clickable(cancelTouch, indication = null, role = Role.Button, onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier.pressFeedback(cancelTouch).clip(RoundedCornerShape(12.dp))
                            .background(RollPalette.SurfaceSubtle)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = RollPalette.Ink, fontSize = 11.sp, fontFamily = RollSans, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                    }
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(3.5.dp).clip(CircleShape)
                    .background(RollPalette.SurfaceSubtle)
                    .drawBehind {
                        val barW = size.width * displayed.value.coerceIn(0f, 1f)
                        if (barW > 0f) {
                            drawRect(RollPalette.Accent, size = Size(barW, size.height))
                        }
                    }
            )
            if (!sharing && (speedText.isNotEmpty() || etaText != null || bytesText.isNotEmpty())) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val hasLeadingMeta = speedText.isNotEmpty() || etaText != null
                    val showBytes = bytesText.isNotEmpty() && (this@BoxWithConstraints.maxWidth >= 260.dp || !hasLeadingMeta)
                    if (hasLeadingMeta || showBytes) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (speedText.isNotEmpty()) {
                                Text(speedText, color = RollPalette.Accent, fontSize = 11.sp, fontFamily = RollSans, fontWeight = FontWeight.SemiBold, style = TabularNumStyle, maxLines = 1, softWrap = false)
                            }
                            if (etaText != null) {
                                Text(etaText, color = RollPalette.InkSecondary, fontSize = 11.sp, fontFamily = RollSans, style = TabularNumStyle, maxLines = 1, softWrap = false)
                            }
                            if (showBytes) {
                                Text(
                                    text = bytesText,
                                    modifier = Modifier.weight(1f),
                                    color = RollPalette.InkMuted, fontSize = 11.sp, fontFamily = RollSans, style = TabularNumStyle,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    textAlign = if (hasLeadingMeta) TextAlign.End else TextAlign.Start
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RollRetryStrip(
    retryCount: Int,
    reason: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFFFF7F0),
        border = BorderStroke(0.8.dp, RollPalette.Accent.copy(alpha = 0.28f)),
        shadowElevation = 1.dp
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(RollPalette.Accent))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("剩余 ${retryCount} 个文件", color = RollPalette.Ink, fontSize = 13.sp, fontFamily = RollSans, fontWeight = FontWeight.Medium, style = TabularNumStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(reason.ifBlank { "上次保存未完成" }, color = RollPalette.InkSecondary, fontSize = 11.sp, fontFamily = RollSans, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val retryTouch = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp)
                    .clickable(retryTouch, indication = null, role = Role.Button, onClick = onRetry),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.pressFeedback(retryTouch).clip(RoundedCornerShape(12.dp))
                        .background(RollPalette.Accent)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("重试", color = Color.White, fontSize = 11.sp, fontFamily = RollSans, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
            val dismissTouch = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp)
                    .clickable(dismissTouch, indication = null, role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.pressFeedback(dismissTouch).clip(RoundedCornerShape(12.dp))
                        .background(RollPalette.Accent.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("关闭", color = RollPalette.Ink, fontSize = 11.sp, fontFamily = RollSans, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun formatRemaining(seconds: Long): String {
    if (seconds <= 0L) return ""
    return when {
        seconds < 60L -> "约 ${seconds} 秒"
        seconds < 3600L -> {
            val m = seconds / 60L
            val s = seconds % 60L
            if (s == 0L) "约 ${m} 分钟" else "约 ${m} 分 ${s} 秒"
        }
        else -> {
            val h = seconds / 3600L
            val m = (seconds % 3600L) / 60L
            if (m == 0L) "约 ${h} 小时" else "约 ${h} 小时 ${m} 分"
        }
    }
}

private fun String.isSaveNotice() = startsWith("已保存") || startsWith("已在相册") || startsWith("已另存")

@Composable
private fun StaticCheckMark(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 15.dp
) {
    val path = remember { Path() }
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = this.size.minDimension * 0.125f
        path.reset()
        path.moveTo(w * 0.20f, h * 0.52f)
        path.lineTo(w * 0.42f, h * 0.74f)
        path.lineTo(w * 0.82f, h * 0.28f)
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun SaveNotice(message: String, modifier: Modifier = Modifier) {
    val reduceMotion = LocalReduceMotion.current
    AnimatedContent(
        targetState = message.takeIf { it.isSaveNotice() }.orEmpty(),
        contentKey = { it.isNotEmpty() },
        modifier = modifier,
        contentAlignment = Alignment.Center,
        transitionSpec = {
            if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
            else (slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(150)))
                .togetherWith(fadeOut(tween(130)))
        },
        label = "saved notice"
    ) { notice ->
        if (notice.isNotEmpty()) {
            val shape = RoundedCornerShape(22.dp)
            Row(
                Modifier
                    .clip(shape)
                    .background(RollPalette.Ink.copy(alpha = 0.94f), shape)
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
                    if (reduceMotion) StaticCheckMark(color = RollPalette.OnDark, size = 13.dp)
                    else AnimatedCheckMark(color = RollPalette.OnDark, size = 13.dp)
                }
                Text(
                    text = notice,
                    color = RollPalette.OnDark,
                    fontFamily = RollSans,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TabularNumStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
    val reduceMotion = LocalReduceMotion.current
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
        if (saved) {
            if (reduceMotion) StaticCheckMark(color = fg, size = 14.dp)
            else AnimatedCheckMark(color = fg, size = 14.dp)
        } else {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isError) RollPalette.Error else RollPalette.InkMuted)
            )
        }
        Text(
            text = message,
            color = fg,
            fontFamily = RollSans,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            style = TabularNumStyle,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
