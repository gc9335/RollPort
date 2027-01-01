package studio.rollport.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.isActive
import studio.rollport.RollActions
import studio.rollport.Shot
import java.time.LocalDate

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
    val latestShot by rememberUpdatedState(shot)
    val reduceMotion = LocalReduceMotion.current

    val cacheFull = cache.getThumb(session, shot, dense = false)
    val cacheCompact = if (cacheFull == null) cache.getThumb(session, shot, dense = true) else null
    val knownFullHolder = remember(session, photo) { arrayOfNulls<Bitmap>(1) }
    if (cacheFull != null) {
        knownFullHolder[0] = cacheFull
    }
    val knownFull = cacheFull ?: knownFullHolder[0]?.takeUnless { it.isRecycled }

    var displayed by remember(session, photo) { mutableStateOf(knownFull ?: cacheCompact) }
    var displayedFull by remember(session, photo) { mutableStateOf(knownFull != null) }
    var loadedOnce by remember(session, photo) { mutableStateOf(knownFull != null || cacheCompact != null) }
    var failedEmpty by remember(session, photo) { mutableStateOf(false) }
    var reveal by remember(session, photo) { mutableStateOf<Animatable<Float, *>?>(null) }

    val activeBitmap = knownFull ?: displayed?.takeUnless { it.isRecycled } ?: cacheCompact
    val hasFull = knownFull != null || displayedFull
    val needsLoad = activeBitmap == null || (!dense && !hasFull)

    if (needsLoad || reveal != null) {
        LaunchedEffect(session, photo, dense, localOnly) {
            if (!needsLoad) return@LaunchedEffect
            val freshHit = cache.getThumb(session, latestShot, dense)
            if (freshHit != null && !freshHit.isRecycled) {
                if (!dense || !displayedFull) {
                    if (!dense) knownFullHolder[0] = freshHit
                    displayed = freshHit
                    if (!dense) displayedFull = true
                    loadedOnce = true
                    failedEmpty = false
                }
                return@LaunchedEffect
            }

            val start = android.os.SystemClock.uptimeMillis()
            var completedNormally = false
            try {
                val image = actions.thumb(latestShot, dense, localOnly) { compact ->
                    // 仅在协程活跃、仍为当前 Photo 且尚未显示/缓存任何图时临时展示，防止好图被低清或旧回调覆写
                    if (
                        coroutineContext.isActive &&
                        latestShot.cover == photo &&
                        !compact.isRecycled &&
                        displayed == null &&
                        !displayedFull &&
                        knownFullHolder[0] == null &&
                        cache.getThumb(session, latestShot, dense = true) == null
                    ) {
                        displayed = compact
                        loadedOnce = true
                        failedEmpty = false
                    }
                }
                completedNormally = true
                if (image != null && !image.isRecycled && latestShot.cover == photo) {
                    cache.putThumb(session, latestShot, image, dense)
                    if (!dense || !displayedFull) {
                        val shouldFade = !loadedOnce &&
                            !reduceMotion &&
                            displayed == null &&
                            knownFullHolder[0] == null &&
                            android.os.SystemClock.uptimeMillis() - start > 90
                        if (shouldFade) reveal = Animatable(0.78f)
                        if (!dense) knownFullHolder[0] = image
                        displayed = image
                        if (!dense) displayedFull = true
                        loadedOnce = true
                        failedEmpty = false
                        reveal?.animateTo(1f, tween(90))
                    }
                }
            } finally {
                reveal = null
                if (
                    completedNormally &&
                    displayed == null &&
                    knownFullHolder[0] == null &&
                    cache.getThumb(session, latestShot, dense = true) == null &&
                    !localOnly
                ) {
                    failedEmpty = true
                }
            }
        }
    }

    if (activeBitmap != null) {
        val fade = reveal
        TileImage(activeBitmap, photo.name, if (fade == null) modifier else modifier.graphicsLayer { alpha = fade.value })
    } else {
        Box(modifier.background(RollPalette.SurfaceSubtle), contentAlignment = Alignment.Center) {
            if (failedEmpty && !localOnly) Text(
                photo.name, Modifier.padding(5.dp), color = RollPalette.InkSecondary,
                fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 统一的中心等比满铺裁切绘制核心（全部/按日网格、拼图墙、月份封面、日历扇面/底部与捏合残影共用）：
 * 直接按已校正 EXIF 方向的 Bitmap 实际尺寸中心等比裁切铺满目标矩形，无内衬留白或边框、无变形、不新建裁切 Bitmap。
 */
internal fun DrawScope.drawCroppedPhotoTile(
    image: ImageBitmap,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    outerCornerPx: Float = 0f,
    outerClipPath: Path? = null
) {
    if (width <= 0f || height <= 0f || image.width <= 0 || image.height <= 0) return
    val dst = coverFloatBounds(left, top, width, height)
    if (dst.width <= 0 || dst.height <= 0) return
    val src = computeCenterCropSource(image.width, image.height, dst.width.toFloat(), dst.height.toFloat())
    if (src.width <= 0 || src.height <= 0) return

    val drawBlock: DrawScope.() -> Unit = {
        drawImage(
            image = image,
            srcOffset = IntOffset(src.left, src.top),
            srcSize = IntSize(src.width, src.height),
            dstOffset = IntOffset(dst.left, dst.top),
            dstSize = IntSize(dst.width, dst.height),
            filterQuality = FilterQuality.Low
        )
    }

    if (outerCornerPx > 0.5f && outerClipPath != null) {
        outerClipPath.rewind()
        outerClipPath.addRoundRect(
            RoundRect(
                rect = Rect(left, top, left + width, top + height),
                cornerRadius = CornerRadius(outerCornerPx, outerCornerPx)
            )
        )
        clipPath(outerClipPath, block = drawBlock)
    } else {
        clipRect(left = left, top = top, right = left + width, bottom = top + height, block = drawBlock)
    }
}

@Composable
private fun TileImage(bitmap: Bitmap, name: String, modifier: Modifier) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Canvas(
        modifier = modifier.semantics {
            contentDescription = name
            role = Role.Image
        }
    ) {
        drawCroppedPhotoTile(
            image = image,
            left = 0f,
            top = 0f,
            width = size.width,
            height = size.height
        )
    }
}

private class TileMotionState(selected: Boolean, selectionMode: Boolean) {
    var lastSelected = selected
    var lastMode = selectionMode
    var drawingCheck = selected
    var selectProgress by mutableFloatStateOf(if (selected) 1f else 0f)
    var modeProgress by mutableFloatStateOf(if (selectionMode) 1f else 0f)
    var animating by mutableStateOf(false)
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
    val cornerDp = when { columns <= 2 -> 12.dp; columns == 3 -> 7.dp; columns <= 5 -> 4.dp; else -> 2.dp }
    val shape = remember(cornerDp) { RoundedCornerShape(cornerDp) }
    val pad = if (compact) 3.dp else 6.dp
    val reduceMotion = LocalReduceMotion.current
    val burstView = LocalBurstView.current
    val burstCount = burstView?.groups?.get(shot.id)?.size ?: 0
    val isBurstCover = burstCount > 1
    val burstFolded = isBurstCover && burstView != null && burstView.isFolded(shot.id)
    val burstToggle = if (isBurstCover && !selectionMode && !burstFolded) LocalBurstToggle.current else null
    val animateMode = !tiny && !dense
    val motion = remember(shot) { TileMotionState(selected, selectionMode) }
    val selChanged = motion.lastSelected != selected
    val modeChanged = motion.lastMode != selectionMode
    if ((reduceMotion || (modeChanged && !selChanged && !animateMode)) && (selChanged || modeChanged || motion.animating)) {
        SideEffect {
            motion.lastSelected = selected; motion.lastMode = selectionMode; motion.drawingCheck = selected
            motion.selectProgress = if (selected) 1f else 0f; motion.modeProgress = if (selectionMode) 1f else 0f
            motion.animating = false
        }
    }
    if (!reduceMotion && (selChanged || (modeChanged && animateMode) || motion.animating)) {
        LaunchedEffect(shot, selected, selectionMode) {
            motion.animating = true
            val prevSel = motion.lastSelected; val prevMode = motion.lastMode
            motion.lastSelected = selected; motion.lastMode = selectionMode; motion.drawingCheck = selected
            val targetSel = if (selected) 1f else 0f; val targetMode = if (selectionMode) 1f else 0f
            val startSel = motion.selectProgress.coerceIn(0f, 1f); val startMode = motion.modeProgress
            if (!animateMode) motion.modeProgress = targetMode
            val runSel = prevSel != selected || startSel != targetSel
            val runMode = animateMode && (prevMode != selectionMode || startMode != targetMode)
            when {
                runSel && runMode && selected && selectionMode -> animate(startSel, 1f, animationSpec = spring(0.60f, 540f)) { v, _ ->
                    motion.selectProgress = v; motion.modeProgress = maxOf(startMode, v.coerceIn(0f, 1f))
                }
                runSel && runMode -> animate(0f, 1f, animationSpec = tween(130)) { t, _ ->
                    motion.selectProgress = startSel + (targetSel - startSel) * t
                    motion.modeProgress = startMode + (targetMode - startMode) * t
                }
                runSel -> animate(startSel, targetSel, animationSpec = if (selected && !tiny) spring(0.60f, 540f) else tween(if (tiny) 105 else 140)) { v, _ ->
                    motion.selectProgress = v
                }
                runMode -> animate(startMode, targetMode, animationSpec = tween(if (selectionMode) 140 else 110)) { v, _ ->
                    motion.modeProgress = v
                }
            }
            motion.selectProgress = targetSel; motion.modeProgress = targetMode; motion.animating = false
        }
    }
    val sizedModifier = if (tileHeight != null) modifier.fillMaxWidth().height(tileHeight) else modifier.aspectRatio(1f)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        sizedModifier
            .graphicsLayer { this.shape = shape; clip = true }
            .combinedClickable(interactionSource = interactionSource, indication = null, onClick = onClick, onLongClick = onLongClick, role = Role.Button)
            .drawWithContent {
                drawContent()
                val rawSp = if (reduceMotion) (if (selected) 1f else 0f) else motion.selectProgress
                val sp = rawSp.coerceIn(0f, 1f)
                val mp = (if (reduceMotion || !animateMode) (if (selectionMode) 1f else 0f) else motion.modeProgress).coerceIn(0f, 1f)
                if (sp > 0.001f) {
                    drawRect(RollPalette.Accent, alpha = 0.12f * sp)
                    val edgePx = (when { tiny -> 1.25.dp; compact -> 1.5.dp; else -> 1.75.dp }).toPx()
                    if (size.minDimension > edgePx) {
                        val half = edgePx * 0.5f
                        val r = (cornerDp.toPx() - half).coerceAtLeast(0f)
                        drawRoundRect(
                            RollPalette.Accent, Offset(half, half), Size(size.width - edgePx, size.height - edgePx),
                            CornerRadius(r, r), alpha = sp, style = Stroke(edgePx)
                        )
                    }
                }
                val badgeAlpha = maxOf(mp, sp)
                if (badgeAlpha > 0.001f) {
                    val baseR = (when { tiny -> 13.dp; compact -> 15.dp; else -> 21.dp }).toPx() * 0.5f
                    val padPx = pad.toPx()
                    val cx = size.width - padPx - baseR; val cy = padPx + baseR; val center = Offset(cx, cy)
                    val r = baseR * (0.76f + 0.24f * badgeAlpha) * (1f + (rawSp - 1f).coerceAtLeast(0f) * 1.15f)
                    drawCircle(Color(0x4A191918), r, center, alpha = badgeAlpha * (1f - sp * 0.75f))
                    if (sp > 0.001f) drawCircle(RollPalette.Accent, r * (0.42f + 0.58f * sp), center, alpha = sp * badgeAlpha)
                    val ringPx = (if (compact) 1.dp else 1.35.dp).toPx()
                    drawCircle(Color.White, r - ringPx * 0.5f, center, alpha = badgeAlpha * (0.88f + 0.12f * sp), style = Stroke(ringPx))
                    val checkT = ((sp - 0.12f) / 0.88f).coerceIn(0f, 1f)
                    val checkAlpha = checkT * badgeAlpha
                    if (checkAlpha > 0.01f) {
                        val drawT = if (motion.drawingCheck) checkT else 1f
                        val x0 = cx - r * 0.36f; val y0 = cy + r * 0.02f
                        val x1 = cx - r * 0.10f; val y1 = cy + r * 0.28f
                        val x2 = cx + r * 0.37f; val y2 = cy - r * 0.25f
                        val t1 = (drawT / 0.35f).coerceIn(0f, 1f)
                        val strokeW = (if (compact) 1.35.dp else 1.8.dp).toPx()
                        drawLine(RollPalette.OnDark, Offset(x0, y0), Offset(x0 + (x1 - x0) * t1, y0 + (y1 - y0) * t1), strokeW, StrokeCap.Round, alpha = checkAlpha)
                        if (drawT > 0.35f) {
                            val t2 = ((drawT - 0.35f) / 0.65f).coerceIn(0f, 1f)
                            drawLine(RollPalette.OnDark, Offset(x1, y1), Offset(x1 + (x2 - x1) * t2, y1 + (y2 - y1) * t2), strokeW, StrokeCap.Round, alpha = checkAlpha)
                        }
                    }
                }
            }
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
        if ((saved || rawSaved) && !selectionMode && !burstFolded) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(pad)
                    .background(RollPalette.Ink.copy(alpha = 0.81f), CircleShape)
                    .padding(if (compact) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RollIcons.Check(RollPalette.OnDark, size = if (compact) 8.dp else 11.dp)
                val partialTag = when {
                    compact || !shot.paired -> null
                    saved && !rawSaved -> " JPG"
                    !saved && rawSaved -> {
                        val rawTag = if (shot.files(studio.rollport.DownloadFormat.BOTH).any {
                                it.raw && it.name.endsWith(".nef", ignoreCase = true)
                            }) "NEF" else "RAW"
                        " $rawTag"
                    }
                    else -> null
                }
                if (partialTag != null) {
                    Text(
                        partialTag, fontSize = 9.sp, lineHeight = 11.sp, color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (isBurstCover) {
            BurstBadge(
                shotId = shot.id,
                count = burstCount,
                folded = burstFolded,
                selectionMode = selectionMode,
                compact = compact,
                tiny = tiny,
                pad = pad,
                reduceMotion = reduceMotion,
                onCollapse = { burstToggle?.invoke(shot.id) },
                modifier = Modifier.align(Alignment.BottomStart)
            )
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
