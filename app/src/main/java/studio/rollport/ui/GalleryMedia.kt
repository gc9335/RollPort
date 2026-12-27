package studio.rollport.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.rollport.RollActions
import studio.rollport.Shot
import java.time.LocalDate
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** Month covers share the on-demand thumbnail cache with the day grid. */
@Composable
internal fun Thumbnail(
    shot: Shot,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
    localOnly: Boolean = false
) {
    val photo = shot.cover
    val hit = remember(session, photo, dense) { cache.getThumb(session, shot, dense) }
    if (hit != null) {
        // Fast path for recycled cells. No scope, transition, placeholder or extra GPU layer.
        TileImage(hit, photo.name, modifier)
        return
    }
    var thumbnail by remember(session, photo) { mutableStateOf(cache.getThumb(session, shot, dense = true)) }
    var loading by remember(session, photo) { mutableStateOf(thumbnail == null) }
    var reveal by remember(session, photo, dense) { mutableStateOf<Animatable<Float, *>?>(null) }
    LaunchedEffect(session, photo, dense, localOnly) {
        val start = android.os.SystemClock.uptimeMillis()
        try {
            val image = actions.thumb(shot, dense, localOnly) { compact ->
                thumbnail = compact
            } ?: return@LaunchedEffect
            cache.putThumb(session, shot, image, dense)
            val animate = thumbnail == null && android.os.SystemClock.uptimeMillis() - start > 90
            if (animate) reveal = Animatable(0.62f)
            thumbnail = image
            reveal?.let { it.animateTo(1f, tween(105)) }
        } finally {
            reveal = null
            loading = false
        }
    }

    val bitmap = thumbnail
    if (bitmap != null) {
        val fade = reveal
        TileImage(bitmap, photo.name, if (fade == null) modifier else modifier.graphicsLayer { alpha = fade.value })
    } else {
        Box(modifier.background(RollPalette.SurfaceSubtle), contentAlignment = Alignment.Center) {
            if (!loading && !localOnly) Text(
                photo.name, Modifier.padding(5.dp), color = RollPalette.InkSecondary,
                fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal data class TileBackdrop(
    val start: Color,
    val end: Color,
    val horizontal: Boolean
)

private val DefaultTileBackdrop = TileBackdrop(
    start = Color(0xFFF3F0E9),
    end = Color(0xFFEBE6DC),
    horizontal = true
)
private val TileFrameOutline = Color(0x2C1A1A18)
private val TileFrameSoftShadow = Color(0x161A1A18)
private val BackdropCache = WeakHashMap<Bitmap, TileBackdrop>()

/**
 * 极速 6 点边缘取色并与暖纸底色柔和融合（WeakHashMap 随 Bitmap 生命周期缓存），
 * 零模糊、零大对象分配、不读文件，让竖拍与横拍边缘自然延展而非粗暴留黑白块。
 */
internal fun sampleTileBackdrop(bitmap: Bitmap): TileBackdrop {
    synchronized(BackdropCache) {
        BackdropCache[bitmap]?.let { return it }
    }
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return DefaultTileBackdrop
    if (bitmap.config == Bitmap.Config.HARDWARE) return DefaultTileBackdrop

    val w = bitmap.width
    val h = bitmap.height
    val portrait = h > w

    fun sampleAverage(xs: IntArray, ys: IntArray): Color {
        var r = 0L
        var g = 0L
        var b = 0L
        val n = xs.size.coerceAtMost(ys.size).coerceAtLeast(1)
        for (i in 0 until n) {
            val px = bitmap.getPixel(xs[i].coerceIn(0, w - 1), ys[i].coerceIn(0, h - 1))
            r += (px shr 16) and 0xFF
            g += (px shr 8) and 0xFF
            b += px and 0xFF
        }
        val raw = Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
        val luma = 0.299f * raw.red + 0.587f * raw.green + 0.114f * raw.blue
        val blend = if (luma < 0.24f) 0.20f else 0.30f
        return lerpColor(RollPalette.SurfaceSubtle, raw, blend)
    }

    val sampled = runCatching {
        if (portrait) {
            val xLeft = (w * 0.10f).roundToInt()
            val xRight = (w * 0.90f).roundToInt()
            val ys = intArrayOf((h * 0.22f).roundToInt(), h / 2, (h * 0.78f).roundToInt())
            TileBackdrop(
                start = sampleAverage(intArrayOf(xLeft, xLeft, xLeft), ys),
                end = sampleAverage(intArrayOf(xRight, xRight, xRight), ys),
                horizontal = true
            )
        } else {
            val yTop = (h * 0.10f).roundToInt()
            val yBottom = (h * 0.90f).roundToInt()
            val xs = intArrayOf((w * 0.22f).roundToInt(), w / 2, (w * 0.78f).roundToInt())
            TileBackdrop(
                start = sampleAverage(xs, intArrayOf(yTop, yTop, yTop)),
                end = sampleAverage(xs, intArrayOf(yBottom, yBottom, yBottom)),
                horizontal = false
            )
        }
    }.getOrDefault(DefaultTileBackdrop)

    synchronized(BackdropCache) {
        BackdropCache[bitmap] = sampled
    }
    return sampled
}

/**
 * 统一的原比例缩略图绘制核心（网格、拼图墙、日历底部/展开、月份封面与跨列捏合残影共用）：
 * 始终以 EXIF 校正后的 Bitmap 实际宽高比居中完整呈现，绝不裁剪拉伸；
 * 与外框比例不同时使用同图柔和暖纸渐变延展底色 + 清晰相纸轮廓线。
 */
internal fun DrawScope.drawFittedPhotoTile(
    image: ImageBitmap,
    backdrop: TileBackdrop,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    outerCornerPx: Float,
    clipPath: Path,
    outerClipPath: Path = clipPath
) {
    if (width <= 1f || height <= 1f || image.width <= 0 || image.height <= 0) return

    val imgRatio = image.width.toFloat() / image.height.toFloat()
    val boxRatio = width / height
    val showMat = abs(imgRatio / boxRatio - 1f) >= 0.04f

    fun drawBody() {
        val bgBrush = if (backdrop.horizontal) {
            Brush.horizontalGradient(
                colors = listOf(backdrop.start, lerpColor(backdrop.start, backdrop.end, 0.5f), backdrop.end),
                startX = left,
                endX = left + width
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(backdrop.start, lerpColor(backdrop.start, backdrop.end, 0.5f), backdrop.end),
                startY = top,
                endY = top + height
            )
        }
        drawRect(brush = bgBrush, topLeft = Offset(left, top), size = Size(width, height))

        val minDim = minOf(width, height)
        val inset = if (showMat) (minDim * 0.042f).coerceIn(1.dp.toPx(), 4.dp.toPx()) else 0f
        val availW = (width - inset * 2f).coerceAtLeast(1f)
        val availH = (height - inset * 2f).coerceAtLeast(1f)
        val innerW: Float
        val innerH: Float
        if (imgRatio > availW / availH) {
            innerW = availW
            innerH = (availW / imgRatio).coerceAtLeast(1f)
        } else {
            innerH = availH
            innerW = (availH * imgRatio).coerceAtLeast(1f)
        }
        val innerLeft = left + (width - innerW) / 2f
        val innerTop = top + (height - innerH) / 2f
        val dstOffset = IntOffset(innerLeft.roundToInt(), innerTop.roundToInt())
        val dstSize = IntSize(innerW.roundToInt().coerceAtLeast(1), innerH.roundToInt().coerceAtLeast(1))

        if (!showMat) {
            drawImage(
                image = image,
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = FilterQuality.Low
            )
            return
        }

        val innerCorner = if (outerCornerPx > 0.5f) {
            (outerCornerPx * 0.55f).coerceIn(1.5.dp.toPx(), 5.dp.toPx())
        } else {
            (minDim * 0.032f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())
        }
        val innerRadius = CornerRadius(innerCorner, innerCorner)

        // 柔和底衬微影，让完整相纸前景与淡彩底色自然分离
        drawRoundRect(
            color = TileFrameSoftShadow,
            topLeft = Offset(innerLeft, innerTop + 0.8.dp.toPx()),
            size = Size(innerW, innerH),
            cornerRadius = innerRadius
        )

        clipPath.rewind()
        clipPath.addRoundRect(
            RoundRect(
                rect = Rect(innerLeft, innerTop, innerLeft + innerW, innerTop + innerH),
                cornerRadius = innerRadius
            )
        )
        clipPath(clipPath) {
            drawImage(
                image = image,
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = FilterQuality.Low
            )
        }

        drawRoundRect(
            color = TileFrameOutline,
            topLeft = Offset(innerLeft, innerTop),
            size = Size(innerW, innerH),
            cornerRadius = innerRadius,
            style = Stroke(width = 0.65.dp.toPx())
        )
    }

    if (outerCornerPx > 0.5f) {
        outerClipPath.rewind()
        outerClipPath.addRoundRect(
            RoundRect(
                rect = Rect(left, top, left + width, top + height),
                cornerRadius = CornerRadius(outerCornerPx, outerCornerPx)
            )
        )
        clipPath(outerClipPath) {
            drawBody()
        }
    } else {
        drawBody()
    }
}

@Composable
private fun TileImage(bitmap: Bitmap, name: String, modifier: Modifier) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val backdrop = remember(bitmap) { sampleTileBackdrop(bitmap) }
    val clipPath = remember { Path() }
    Canvas(
        modifier = modifier.semantics {
            contentDescription = name
            role = Role.Image
        }
    ) {
        drawFittedPhotoTile(
            image = image,
            backdrop = backdrop,
            left = 0f,
            top = 0f,
            width = size.width,
            height = size.height,
            outerCornerPx = 0f,
            clipPath = clipPath
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhotoGridTile(
    session: Int, shot: Shot, saved: Boolean, rawSaved: Boolean, dense: Boolean,
    columns: Int, selectionMode: Boolean,
    selected: Boolean, cache: RollMediaCache, actions: RollActions,
    onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier,
    tileHeight: Dp? = null
) {
    val compact = columns > 3
    val tiny = columns >= 7
    val shape = remember(columns) {
        RoundedCornerShape(
            when {
                columns <= 2 -> 12.dp
                columns == 3 -> 7.dp
                columns <= 5 -> 4.dp
                else -> 2.dp
            }
        )
    }
    val inset = if (selectionMode) animateFloatAsState(
        if (selected) 0.918f else 1f, spring(0.76f, 615f), label = "photo selection"
    ) else null
    val pad = if (compact) 3.dp else 6.dp
    val sizedModifier = if (tileHeight != null) {
        modifier.fillMaxWidth().height(tileHeight)
    } else {
        modifier.aspectRatio(1f)
    }
    Box(
        sizedModifier
            .graphicsLayer {
                this.shape = shape
                clip = true
                scaleX = inset?.value ?: 1f
                scaleY = scaleX
            }
            .then(if (selected) Modifier.border(2.dp, RollPalette.Accent, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
    ) {
        Thumbnail(shot, session, cache, actions, Modifier.fillMaxSize(), dense = dense)
        if (shot.negative != null && !tiny && !(selectionMode && compact)) {
            val tag = when {
                !shot.paired -> photoFormatTag(shot.cover)
                compact -> "+RAW"
                else -> "JPG + NEF"
            }
            Text(
                tag,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(pad)
                    .background(Color(0xA9191918), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                fontSize = if (compact) 8.sp else 9.sp,
                lineHeight = 12.sp,
                maxLines = 1,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
        if (selectionMode) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(pad)
                    .size(if (compact) 15.dp else 21.dp)
                    .clip(CircleShape)
                    .background(if (selected) RollPalette.Accent else Color(0x55FFFFFF))
                    .border(1.25.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(selected, enter = checkEnter, exit = checkExit) {
                    RollIcons.Check(RollPalette.OnDark, size = if (compact) 9.dp else 12.dp)
                }
            }
        }
        if (saved && !selectionMode) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(pad)
                    .background(RollPalette.Ink.copy(alpha = 0.81f), CircleShape)
                    .padding(if (compact) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RollIcons.Check(RollPalette.OnDark, size = if (compact) 8.dp else 11.dp)
                if (!compact && shot.paired && !rawSaved) {
                    Text(
                        " JPG", fontSize = 9.sp, lineHeight = 11.sp, color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
internal fun MonthCover(
    date: LocalDate?, shots: List<Shot>, session: Int,
    cache: RollMediaCache, actions: RollActions, onOpen: () -> Unit
) {
    val title = if (date == null) "日期未知" else "${date.monthValue}月"
    val subtitle = if (date == null) "${shots.size} 张" else "${date.year}年  ·  ${shots.size} 张"
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.94f)
            .clip(RoundedCornerShape(17.dp))
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = "$title $subtitle" }
    ) {
        Thumbnail(shots.first(), session, cache, actions, Modifier.fillMaxSize(), dense = true)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.32f to Color.Transparent, 1f to Color(0xB0000000)
                )
            )
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
    }
}
