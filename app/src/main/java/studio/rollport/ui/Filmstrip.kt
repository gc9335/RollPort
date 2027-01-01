package studio.rollport.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay
import studio.rollport.RollActions
import studio.rollport.Shot

/**
 * 大图顶部序号/总数按钮：内置微型胶片图标与“展开胶片”语义，作为横竖屏统一的胶片选片入口。
 */
@Composable
internal fun FilmstripToggleChip(
    currentIndex: Int,
    totalCount: Int,
    expanded: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (expanded) {
        RollPalette.Accent.copy(alpha = 0.12f)
    } else {
        RollPalette.SurfaceSubtle
    }
    val borderColor = if (expanded) {
        RollPalette.Accent.copy(alpha = 0.65f)
    } else {
        RollPalette.Border
    }
    val iconColor = if (expanded) RollPalette.Accent else RollPalette.InkSecondary
    val textColor = if (expanded) RollPalette.Accent else RollPalette.InkMuted
    val shape = RoundedCornerShape(10.dp)

    Surface(
        shape = shape,
        color = bgColor,
        border = BorderStroke(0.8.dp, borderColor),
        modifier = modifier
            .clip(shape)
            .semantics(mergeDescendants = true) {
                contentDescription = if (expanded) "收起胶片" else "展开胶片"
            }
            .clickable(
                enabled = enabled && totalCount > 0,
                role = Role.Button,
                onClick = onToggle
            )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 7.dp,
                vertical = if (compact) 2.dp else 3.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilmstripMiniIcon(
                color = iconColor,
                modifier = Modifier.size(
                    width = if (compact) 11.dp else 12.dp,
                    height = if (compact) 9.dp else 10.dp
                )
            )
            Text(
                text = "${currentIndex + 1}/$totalCount",
                color = textColor,
                fontSize = if (compact) 11.sp else 11.5.sp,
                fontFamily = RollSans,
                fontWeight = if (expanded) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

/**
 * 单层浮动胶片选片条，覆盖大图上方且不影响大图布局、位置和 Hero 返回动画。
 */
@Composable
internal fun FilmstripOverlay(
    visible: Boolean,
    shots: List<Shot>,
    currentIndex: Int,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    isLandscape: Boolean,
    availableHeight: Dp,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val listState = rememberLazyListState()
    var peekShot by remember(session) { mutableStateOf<Shot?>(null) }
    var wasVisible by remember(session) { mutableStateOf(false) }

    // 高度充裕时启用长按放大预览（仅缓存），紧凑横屏自动省略长按以免遮挡底部信息
    val enableLongPressPeek = !isLandscape && availableHeight >= 480.dp

    val isScrolling by remember(listState) {
        derivedStateOf { listState.isScrollInProgress }
    }
    var settled by remember(session) { mutableStateOf(true) }

    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            settled = false
            peekShot = null
        } else {
            delay(110L)
            settled = true
        }
    }

    LaunchedEffect(visible, shots.isEmpty(), session) {
        if (!visible || shots.isEmpty()) {
            wasVisible = false
            peekShot = null
        }
    }

    val visibleKeys by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.mapTo(HashSet()) { it.key }
        }
    }

    val enterAnim = if (reduceMotion) {
        EnterTransition.None
    } else {
        fadeIn(tween(160, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(180, easing = FastOutSlowInEasing)) { -it / 4 }
    }
    val exitAnim = if (reduceMotion) {
        ExitTransition.None
    } else {
        fadeOut(tween(130, easing = FastOutSlowInEasing)) +
            slideOutVertically(tween(140, easing = FastOutSlowInEasing)) { -it / 5 }
    }

    AnimatedVisibility(
        visible = visible && shots.isNotEmpty(),
        enter = enterAnim,
        exit = exitAnim,
        modifier = modifier
    ) {
        val barHeight = if (isLandscape) 60.dp else 72.dp
        val itemWidth = if (isLandscape) 38.dp else 44.dp
        val itemHeight = if (isLandscape) 46.dp else 54.dp
        val itemSpacing = if (isLandscape) 6.dp else 7.dp

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = RollPalette.Surface.copy(alpha = 0.94f),
                border = BorderStroke(0.8.dp, RollPalette.Border),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 6.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        // 最小端距容纳选中态放大；短列表整组居中，长列表首尾铺满并居中跟随、到首尾自然卡边
                        val edgePadding = 6.dp
                        val density = LocalDensity.current
                        val viewportPx = with(density) { maxWidth.roundToPx() }
                        val itemWidthPx = with(density) { itemWidth.roundToPx() }
                        val spacingPx = with(density) { itemSpacing.roundToPx() }
                        val edgePadPx = with(density) { edgePadding.roundToPx() }
                        val stepPx = (itemWidthPx + spacingPx).coerceAtLeast(1)
                        val totalItemsPx = if (shots.isEmpty()) {
                            0
                        } else {
                            shots.size * itemWidthPx + (shots.size - 1) * spacingPx
                        }
                        val maxScrollPx = (totalItemsPx + edgePadPx * 2 - viewportPx).coerceAtLeast(0)
                        val fitsAll = maxScrollPx == 0
                        val arrangement = if (fitsAll) {
                            Arrangement.spacedBy(itemSpacing, Alignment.CenterHorizontally)
                        } else {
                            Arrangement.spacedBy(itemSpacing)
                        }

                        var lastViewportPx by remember(session) { mutableIntStateOf(-1) }
                        var lastStepPx by remember(session) { mutableIntStateOf(-1) }
                        var lastShotCount by remember(session) { mutableIntStateOf(-1) }

                        // 单向同步：仅在展开、页码、尺寸或列表变化时精确定位；手势滚动绝不反向驱动 pager
                        LaunchedEffect(visible, currentIndex, shots.size, viewportPx, stepPx, session) {
                            if (!visible || shots.isEmpty() || viewportPx <= 0) return@LaunchedEffect
                            val target = currentIndex.coerceIn(0, shots.lastIndex)
                            val desiredScrollPx = target * stepPx + edgePadPx - (viewportPx - itemWidthPx) / 2
                            val clampedScrollPx = desiredScrollPx.coerceIn(0, maxScrollPx)
                            val targetIndex = (clampedScrollPx / stepPx).coerceIn(0, shots.lastIndex)
                            val targetOffset = (clampedScrollPx - targetIndex * stepPx).coerceAtLeast(0)

                            val firstOpen = !wasVisible
                            val layoutChanged = viewportPx != lastViewportPx ||
                                stepPx != lastStepPx ||
                                shots.size != lastShotCount
                            val currentScrollPx = listState.firstVisibleItemIndex * stepPx +
                                listState.firstVisibleItemScrollOffset
                            val deltaPx = abs(clampedScrollPx - currentScrollPx)
                            val immediate = firstOpen ||
                                reduceMotion ||
                                fitsAll ||
                                layoutChanged ||
                                listState.layoutInfo.visibleItemsInfo.isEmpty() ||
                                deltaPx > stepPx * 6

                            if (firstOpen || layoutChanged || deltaPx > 1) {
                                if (immediate) {
                                    listState.scrollToItem(index = targetIndex, scrollOffset = targetOffset)
                                } else {
                                    listState.animateScrollToItem(index = targetIndex, scrollOffset = targetOffset)
                                }
                            }
                            lastViewportPx = viewportPx
                            lastStepPx = stepPx
                            lastShotCount = shots.size
                            wasVisible = true
                        }

                        LazyRow(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = edgePadding),
                            horizontalArrangement = arrangement,
                            verticalAlignment = Alignment.CenterVertically,
                            userScrollEnabled = !fitsAll,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = if (wasVisible || !visible || shots.isEmpty()) 1f else 0f
                                }
                        ) {
                            itemsIndexed(
                                items = shots,
                                key = { _, shot -> shot.id }
                            ) { index, shot ->
                                val selected = index == currentIndex
                                val allowNetworkThumb = !isScrolling && settled && (shot.id in visibleKeys)

                                FilmstripCell(
                                    shot = shot,
                                    session = session,
                                    cache = cache,
                                    actions = actions,
                                    selected = selected,
                                    localOnly = !allowNetworkThumb,
                                    reduceMotion = reduceMotion,
                                    enableLongPress = enableLongPressPeek,
                                    width = itemWidth,
                                    height = itemHeight,
                                    onClick = {
                                        if (!listState.isScrollInProgress) onSelect(index)
                                    },
                                    onPeekStart = {
                                        if (!listState.isScrollInProgress) peekShot = shot
                                    },
                                    onPeekEnd = {
                                        if (peekShot?.id == shot.id) peekShot = null
                                    }
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .height(if (isLandscape) 24.dp else 28.dp)
                            .background(RollPalette.Border)
                    )

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(RollPalette.SurfaceSubtle)
                            .semantics { contentDescription = "收起胶片" }
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        FilmstripCloseIcon(
                            color = RollPalette.InkSecondary,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            // 长按缩略图时临时显示较大选片（严格 localOnly = true，仅用缓存，松开即恢复）
            val activePeek = peekShot
            if (enableLongPressPeek && activePeek != null) {
                val peekIndex = remember(activePeek.id, shots) {
                    shots.indexOfFirst { it.id == activePeek.id }
                }
                val peekHeight = (availableHeight * 0.30f).coerceIn(156.dp, 224.dp)
                val peekWidth = (peekHeight * 0.88f).coerceAtMost(216.dp)

                FilmstripPeekCard(
                    shot = activePeek,
                    index = peekIndex,
                    totalCount = shots.size,
                    session = session,
                    cache = cache,
                    actions = actions,
                    modifier = Modifier.size(width = peekWidth, height = peekHeight)
                )
            }
        }
    }
}

@Composable
private fun FilmstripCell(
    shot: Shot,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    selected: Boolean,
    localOnly: Boolean,
    reduceMotion: Boolean,
    enableLongPress: Boolean,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    onPeekStart: () -> Unit,
    onPeekEnd: () -> Unit
) {
    val selectionProgress = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            tween(durationMillis = 170, easing = FastOutSlowInEasing)
        },
        label = "filmstrip_cell_selection"
    )
    val shape = remember { RoundedCornerShape(7.dp) }

    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPeekStart by rememberUpdatedState(onPeekStart)
    val currentOnPeekEnd by rememberUpdatedState(onPeekEnd)

    val gestureModifier = if (enableLongPress) {
        Modifier.pointerInput(shot.id) {
            detectTapGestures(
                onTap = { currentOnClick() },
                onLongPress = { currentOnPeekStart() },
                onPress = {
                    try {
                        tryAwaitRelease()
                    } finally {
                        currentOnPeekEnd()
                    }
                }
            )
        }
    } else {
        Modifier.clickable(role = Role.Button, onClick = { currentOnClick() })
    }

    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .graphicsLayer {
                val p = selectionProgress.value
                val scale = 0.94f + 0.13f * p
                scaleX = scale
                scaleY = scale
                alpha = 0.82f + 0.18f * p
            }
            .clip(shape)
            .background(RollPalette.SurfaceSubtle)
            .drawWithContent {
                drawContent()
                val p = selectionProgress.value
                val strokePx = (0.8.dp + 1.2.dp * p).toPx()
                val halfStroke = strokePx / 2f
                val cornerRadius = (7.dp.toPx() - halfStroke).coerceAtLeast(0f)
                drawRoundRect(
                    color = lerp(RollPalette.Border, RollPalette.Accent, p),
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                    style = Stroke(width = strokePx)
                )
            }
            .then(gestureModifier)
    ) {
        Thumbnail(
            shot = shot,
            session = session,
            cache = cache,
            actions = actions,
            modifier = Modifier.fillMaxSize(),
            dense = true,
            localOnly = localOnly
        )
    }
}

@Composable
private fun FilmstripPeekCard(
    shot: Shot,
    index: Int,
    totalCount: Int,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        shape = shape,
        color = RollPalette.Surface,
        border = BorderStroke(1.dp, RollPalette.Border),
        shadowElevation = 10.dp,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RollPalette.Paper)
        ) {
            Thumbnail(
                shot = shot,
                session = session,
                cache = cache,
                actions = actions,
                modifier = Modifier.fillMaxSize(),
                dense = true,
                localOnly = true
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(RollPalette.Ink.copy(alpha = 0.68f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (index >= 0) {
                    Text(
                        text = "${index + 1}/$totalCount",
                        color = RollPalette.OnDark,
                        fontSize = 11.sp,
                        fontFamily = RollSans,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                Text(
                    text = shot.cover.name,
                    color = RollPalette.OnDark.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontFamily = RollSans,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FilmstripMiniIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 1.15.dp.toPx()
        val half = stroke / 2f
        val w = size.width - stroke
        val h = size.height - stroke
        if (w <= 0f || h <= 0f) return@Canvas

        drawRoundRect(
            color = color,
            topLeft = Offset(half, half),
            size = Size(w, h),
            cornerRadius = CornerRadius(1.8.dp.toPx(), 1.8.dp.toPx()),
            style = Stroke(width = stroke)
        )
        val innerLeft = size.width * 0.28f
        val innerRight = size.width * 0.72f
        drawLine(
            color = color,
            start = Offset(innerLeft, half),
            end = Offset(innerLeft, size.height - half),
            strokeWidth = stroke * 0.85f
        )
        drawLine(
            color = color,
            start = Offset(innerRight, half),
            end = Offset(innerRight, size.height - half),
            strokeWidth = stroke * 0.85f
        )
        val midY = size.height * 0.5f
        drawLine(
            color = color,
            start = Offset(half, midY),
            end = Offset(innerLeft, midY),
            strokeWidth = stroke * 0.8f
        )
        drawLine(
            color = color,
            start = Offset(innerRight, midY),
            end = Offset(size.width - half, midY),
            strokeWidth = stroke * 0.8f
        )
    }
}

@Composable
private fun FilmstripCloseIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 1.5.dp.toPx()
        val inset = 1.dp.toPx()
        drawLine(
            color = color,
            start = Offset(inset, inset),
            end = Offset(size.width - inset, size.height - inset),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(size.width - inset, inset),
            end = Offset(inset, size.height - inset),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}
