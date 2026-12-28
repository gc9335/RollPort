package studio.rollport.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.rollport.PhotoDay
import studio.rollport.PhotoMonth
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.photoDays
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

private data class SettleSpec(
    val id: Int,
    val startScale: Float,
    val startAlpha: Float,
    val origin: TransformOrigin,
    val durationMs: Int
)

private data class StickyZoomAnchor(
    val id: Long,
    val anchorY: Float,
    val relativeY: Float,
    val centroid: Offset,
    val originDensity: Float,
    val originColumns: Int,
    val originScrollIndex: Int,
    val originScrollOffset: Int,
    val originFirstKey: Long?,
    val settled: Boolean,
    val scrollIndex: Int,
    val scrollOffset: Int,
    val shotCount: Int,
    val firstShotId: Long?,
    val layout: AlbumLayout,
    val grouped: Boolean
)

private class RotationScrollAnchor(
    val originLandscape: Boolean,
    val originScrollIndex: Int,
    val originScrollOffset: Int,
    val originDensity: Float,
    val originLayout: AlbumLayout,
    val originGrouped: Boolean,
    val originShotCount: Int,
    val originHeadId: Long?,
    var settledInOtherOrientation: Boolean = false,
    var otherScrollIndex: Int = 0,
    var otherScrollOffset: Int = 0
)

private class RotationScrollTracker {
    var lastLandscape: Boolean? = null
    var anchor: RotationScrollAnchor? = null
    var pendingRestore: Pair<Int, Int>? = null
}

@Composable
internal fun AlbumTimeline(
    state: RollState,
    actions: RollActions,
    cache: RollMediaCache,
    album: AlbumNavigation,
    months: List<PhotoMonth>,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onEnterSelection: (Long?) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectionChange: (Set<Long>) -> Unit,
    onToggleSection: (Set<Long>) -> Unit,
    onOpenPhoto: (Long, TransformOrigin) -> Unit,
    modifier: Modifier = Modifier
) {
    val period = album.period
    val overview = album.inMonthOverview
    val focused = album.focusedDay != null
    val activeMonth = if (period == Period.MONTH && album.monthDetailOpen) album.month else null
    val reduceMotion = LocalReduceMotion.current
    val activeGrid = album.grid
    var handledScrollTopId by remember(album) { mutableIntStateOf(0) }

    // 双击底部当前标签平滑回到对应视图顶部（用 handledScrollTopId 防重入，不改自身 key 避免中断平滑滚动）
    LaunchedEffect(album.scrollTopRequest?.id, activeGrid) {
        val req = album.scrollTopRequest ?: return@LaunchedEffect
        if (req.id == handledScrollTopId) return@LaunchedEffect
        handledScrollTopId = req.id
        val target = req.target
        if (target !== activeGrid) return@LaunchedEffect
        if (target.firstVisibleItemIndex == 0 && target.firstVisibleItemScrollOffset == 0) return@LaunchedEffect
        if (reduceMotion) {
            target.scrollToItem(0, 0)
        } else {
            target.animateScrollToItem(0, 0)
        }
    }

    var previous by remember { mutableStateOf(period) }
    var previousOverview by remember { mutableStateOf(overview) }
    var previousFocused by remember { mutableStateOf(focused) }
    var previousMonth by remember { mutableStateOf<YearMonth?>(activeMonth) }
    val entry = remember { Animatable(0f) }
    LaunchedEffect(period, overview, focused, activeMonth, reduceMotion) {
        val startOffset = when {
            period != previous -> if (period.ordinal > previous.ordinal) 1f else -1f
            overview != previousOverview -> if (overview) -0.7f else 0.7f
            focused != previousFocused -> if (focused) 0.7f else -0.7f
            period == Period.MONTH && !overview && activeMonth != previousMonth && previousMonth != null -> {
                // months 按时间倒序：旧月在右（index 更大，点左箭头「上个拍摄月」从左滑入），新月在左（点右箭头「下个拍摄月」从右滑入）
                val oldIdx = months.indexOfFirst { it.month == previousMonth }
                val newIdx = months.indexOfFirst { it.month == activeMonth }
                if (oldIdx >= 0 && newIdx >= 0 && oldIdx != newIdx) {
                    if (newIdx > oldIdx) -0.72f else 0.72f
                } else 0f
            }
            else -> 0f
        }
        previous = period
        previousOverview = overview
        previousFocused = focused
        previousMonth = activeMonth
        if (startOffset != 0f) {
            if (reduceMotion) {
                entry.snapTo(0f)
            } else {
                entry.snapTo(startOffset)
                entry.animateTo(0f, tween(if (abs(startOffset) > 0.85f) 200 else 185, easing = FastOutSlowInEasing))
            }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                val dragX = album.swipeOffsetPx.floatValue
                val tx = size.width * 0.11f * entry.value + dragX
                album.timelineTranslationX = tx
                translationX = tx
                alpha = (1f - abs(entry.value) * 0.38f).coerceIn(0.62f, 1f)
            }
    ) {
        if (overview) {
            MonthOverviewGrid(
                months = months,
                state = state,
                album = album,
                cache = cache,
                actions = actions,
                modifier = Modifier.weight(1f)
            )
        } else {
            val grid = album.grid
            val grouped = period == Period.DAY
            val groups = remember(state.shots, grouped) { photoDays(state.shots, grouped) }
            val newest = state.shots.firstOrNull()?.id
            LaunchedEffect(grid, newest) {
                val atTop = Snapshot.withoutReadObservation { !grid.canScrollBackward && !grid.isScrollInProgress }
                if (atTop && !album.pinching && album.jump == null && album.zoomAnchor == null && !grid.isScrollInProgress) {
                    grid.scrollToItem(0)
                }
            }
            LaunchedEffect(grid, album.jump) {
                val target = album.jump ?: return@LaunchedEffect
                groups.firstOrNull { it.date == target }?.let { grid.scrollToItem(it.index) }
                album.jump = null
            }

            if (period == Period.MONTH && album.monthDetailOpen && months.isNotEmpty()) {
                MonthHeading(months, state, album, cache, actions, selectionMode) {
                    onToggleSection(state.shots.mapTo(linkedSetOf()) { it.id })
                }
            }
            key(grid) {
                DayGrid(
                    state = state,
                    actions = actions,
                    cache = cache,
                    sections = groups,
                    album = album,
                    grouped = grouped,
                    selectionMode = selectionMode,
                    selectedIds = selectedIds,
                    onEnterSelection = onEnterSelection,
                    onToggleSelect = onToggleSelect,
                    onSelectionChange = onSelectionChange,
                    onToggleSection = onToggleSection,
                    onOpenPhoto = onOpenPhoto,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MonthOverviewGrid(
    months: List<PhotoMonth>,
    state: RollState,
    album: AlbumNavigation,
    cache: RollMediaCache,
    actions: RollActions,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var multi = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            multi = true
                        }
                        if (multi) {
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        val cols = if (isLandscape) 4 else 2
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = album.monthOverviewGrid,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 15.dp,
                end = 15.dp,
                top = 5.dp,
                bottom = if (isLandscape) 64.dp else 104.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(months, key = { it.month?.toString() ?: "unknown" }) { group ->
                MonthCover(
                    date = group.month?.atDay(1),
                    shots = group.photos,
                    session = state.session,
                    cache = cache,
                    actions = actions
                ) {
                    album.openMonthDetail(group.month)
                }
            }
        }
    }
}

@Composable
private fun DayGrid(
    state: RollState,
    actions: RollActions,
    cache: RollMediaCache,
    sections: List<PhotoDay>,
    album: AlbumNavigation,
    grouped: Boolean,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onEnterSelection: (Long?) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectionChange: (Set<Long>) -> Unit,
    onToggleSection: (Set<Long>) -> Unit,
    onOpenPhoto: (Long, TransformOrigin) -> Unit,
    modifier: Modifier = Modifier
) {
    val grid = album.grid
    val rail = !selectionMode && sections.size > 1
    val density = album.density
    val isMosaic = album.layout == AlbumLayout.MOSAIC
    val today = remember { LocalDate.now() }
    val yesterday = remember(today) { today.minusDays(1) }
    val reduceMotion = LocalReduceMotion.current
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val singleDay = album.focusedDay != null
    val haptic = LocalHapticFeedback.current
    val latestHaptic by rememberUpdatedState(haptic)
    val scope = rememberCoroutineScope()

    val railState = rememberEdgeRailState()
    val (chosenDay, rawSeekDay) = rememberDaySeekController(grid, sections, album)

    var gridTop by remember { mutableFloatStateOf(0f) }

    // 单层跟手缩放状态：手势全程锁定顺序与网格，零中间提交与跨行飞散
    val liveScale = remember { mutableFloatStateOf(1f) }
    val liveOrigin = remember { mutableStateOf(TransformOrigin.Center) }

    // 短期连续缩放稳定锚点与横竖屏往返首项记忆（非 State 引用，滚动中零重组）
    var stickyAnchor by remember(grid) { mutableStateOf<StickyZoomAnchor?>(null) }
    val rotationTracker = remember(grid) { RotationScrollTracker() }
    var ghostSnapshot by remember(grid) { mutableStateOf<PinchGhostSnapshot?>(null) }
    val ghostProgress = remember(grid) { Animatable(0f) }
    val startedGhostId = remember(grid) { mutableIntStateOf(-1) }
    var ghostJob by remember(grid) { mutableStateOf<Job?>(null) }
    val firstShotId = state.shots.firstOrNull()?.id
    // 通过协程监听 DragInteraction.Start 清理临时锚点，避免手指拖动开始/结束触发整个 DayGrid 重组
    LaunchedEffect(grid) {
        grid.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                stickyAnchor = null
                rotationTracker.anchor = null
                rotationTracker.pendingRestore = null
                ghostJob?.cancel()
                ghostSnapshot = null
                startedGhostId.intValue = -1
            }
        }
    }
    LaunchedEffect(railState.dragging) {
        if (railState.dragging) {
            stickyAnchor = null
            rotationTracker.anchor = null
            rotationTracker.pendingRestore = null
            ghostJob?.cancel()
            ghostSnapshot = null
            startedGhostId.intValue = -1
        }
    }
    LaunchedEffect(album.jump, album.scrollTopRequest?.id) {
        if (album.jump != null || album.scrollTopRequest?.target === grid) {
            stickyAnchor = null
            rotationTracker.anchor = null
            rotationTracker.pendingRestore = null
            ghostJob?.cancel()
            ghostSnapshot = null
            startedGhostId.intValue = -1
        }
    }
    LaunchedEffect(state.session, album.layout, grouped, state.shots.size, firstShotId) {
        stickyAnchor = null
        rotationTracker.anchor = null
        rotationTracker.pendingRestore = null
        ghostJob?.cancel()
        ghostSnapshot = null
        startedGhostId.intValue = -1
    }

    val onSeekDay: (Int) -> Unit = { dayIndex ->
        stickyAnchor = null
        rotationTracker.anchor = null
        rotationTracker.pendingRestore = null
        ghostJob?.cancel()
        ghostSnapshot = null
        startedGhostId.intValue = -1
        rawSeekDay(dayIndex)
    }

    // 唯一收尾协程与过渡状态，新动作同步取消旧协程防止晚到跳动
    val settleProgress = remember { Animatable(1f) }
    var activeSettle by remember(grid) { mutableStateOf<SettleSpec?>(null) }
    val startedSettleId = remember(grid) { mutableIntStateOf(-1) }
    val settleSeq = remember(grid) { mutableIntStateOf(0) }
    val handledAnchorGen = remember(grid) { mutableIntStateOf(-1) }
    var settleJob by remember(grid) { mutableStateOf<Job?>(null) }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        val landscapeFactor = if (isLandscape) (maxWidth / 360.dp).coerceIn(1.45f, 2.15f) else 1f
        val displayDensity = toDisplayDensity(density, landscapeFactor)
        val effectiveCols = toDisplayCols(density, landscapeFactor)
        val spanCols = if (isMosaic) mosaicSpanCols(effectiveCols) else effectiveCols
        val flatMosaicCells = remember(state.shots, effectiveCols, isMosaic, grouped) {
            if (!isMosaic || grouped) emptyList() else buildMosaicCells(state.shots, effectiveCols)
        }
        val groupedMosaicSections = remember(sections, effectiveCols, isMosaic, grouped) {
            if (!isMosaic || !grouped) emptyList() else sections.map { buildMosaicCells(it.shots, effectiveCols) }
        }

        // 在方向变化当次组合内以 withoutReadObservation 读取旋转前精确首项与偏移，滚动中绝不触发重组
        if (rotationTracker.lastLandscape == null) {
            rotationTracker.lastLandscape = isLandscape
        } else if (rotationTracker.lastLandscape != isLandscape) {
            val prevLandscape = rotationTracker.lastLandscape!!
            rotationTracker.lastLandscape = isLandscape
            Snapshot.withoutReadObservation {
                val curIndex = grid.firstVisibleItemIndex
                val curOffset = grid.firstVisibleItemScrollOffset
                val existing = rotationTracker.anchor
                val canRestore = existing != null &&
                    existing.originLandscape == isLandscape &&
                    existing.originLayout == album.layout &&
                    existing.originGrouped == grouped &&
                    abs(existing.originDensity - density) <= 0.005f &&
                    existing.originShotCount == state.shots.size &&
                    existing.originHeadId == firstShotId &&
                    (
                        !existing.settledInOtherOrientation ||
                            (
                                curIndex == existing.otherScrollIndex &&
                                    abs(curOffset - existing.otherScrollOffset) <= 24
                                )
                        )
                if (canRestore && existing != null) {
                    rotationTracker.pendingRestore = existing.originScrollIndex to existing.originScrollOffset
                    rotationTracker.anchor = null
                } else {
                    rotationTracker.pendingRestore = null
                    rotationTracker.anchor = RotationScrollAnchor(
                        originLandscape = prevLandscape,
                        originScrollIndex = curIndex,
                        originScrollOffset = curOffset,
                        originDensity = density,
                        originLayout = album.layout,
                        originGrouped = grouped,
                        originShotCount = state.shots.size,
                        originHeadId = firstShotId
                    )
                }
            }
        }

        LaunchedEffect(isLandscape) {
            stickyAnchor = null
            ghostJob?.cancel()
            ghostSnapshot = null
            startedGhostId.intValue = -1

            val restore = rotationTracker.pendingRestore
            if (restore != null) {
                rotationTracker.pendingRestore = null
                grid.scrollToItem(restore.first, restore.second)
                withFrameNanos { }
                if (
                    !grid.isScrollInProgress &&
                    !album.pinching &&
                    (grid.firstVisibleItemIndex != restore.first ||
                        abs(grid.firstVisibleItemScrollOffset - restore.second) > 2)
                ) {
                    grid.scrollToItem(restore.first, restore.second)
                }
            } else {
                val tracked = rotationTracker.anchor
                if (tracked != null) {
                    withFrameNanos { }
                    withFrameNanos { }
                    if (rotationTracker.anchor === tracked && !grid.isScrollInProgress && !album.pinching) {
                        tracked.otherScrollIndex = grid.firstVisibleItemIndex
                        tracked.otherScrollOffset = grid.firstVisibleItemScrollOffset
                        tracked.settledInOtherOrientation = true
                    }
                }
            }
        }

        val currentDensity = LocalDensity.current
        val metrics = computeGridMetrics(maxWidth, displayDensity, effectiveCols)
        val effectivePad = metrics.pad
        val effectiveGap = metrics.gap
        val tileHeight = metrics.tileHeight
        val startPadPx = with(currentDensity) { effectivePad.toPx() }
        val defaultHeadingPx = with(currentDensity) { 48.dp.roundToPx() }
        val measuredHeadingPx = remember(grid) { mutableIntStateOf(0) }
        val railBottomPad = if (isLandscape) 54.dp else 88.dp
        val gridBottomPad = if (isLandscape) {
            if (selectionMode) 68.dp else 58.dp
        } else {
            if (selectionMode) 146.dp else 103.dp
        }
        SideEffect {
            album.lastStartPadPx = startPadPx
            album.lastTileCornerDp = when {
                effectiveCols <= 2 -> 12.dp
                effectiveCols == 3 -> 7.dp
                effectiveCols <= 5 -> 4.dp
                else -> 2.dp
            }
        }

        val latestStartPadPx by rememberUpdatedState(startPadPx)
        val latestMaxWidth by rememberUpdatedState(maxWidth)
        val latestLandscapeFactor by rememberUpdatedState(landscapeFactor)
        val latestDensityObj by rememberUpdatedState(currentDensity)
        val latestShots by rememberUpdatedState(state.shots)
        val latestSession by rememberUpdatedState(state.session)
        val latestSections by rememberUpdatedState(sections)
        val latestFlatMosaic by rememberUpdatedState(flatMosaicCells)
        val latestGroupedMosaic by rememberUpdatedState(groupedMosaicSections)
        val latestBaseCols by rememberUpdatedState(effectiveCols)
        val latestIsMosaic by rememberUpdatedState(isMosaic)
        val latestGrouped by rememberUpdatedState(grouped)
        val latestStickyAnchor by rememberUpdatedState(stickyAnchor)

        fun resolveHeadingHeightPx(): Int {
            val visible = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.contentType == "date" }?.size?.height
            if (visible != null && visible > 0) {
                measuredHeadingPx.intValue = visible
                return visible
            }
            return measuredHeadingPx.intValue.takeIf { it > 0 } ?: defaultHeadingPx
        }

        fun clearGhost() {
            ghostJob?.cancel()
            ghostSnapshot = null
            startedGhostId.intValue = -1
        }

        fun launchSettle(
            spec: SettleSpec,
            scrollTarget: Pair<Int, Int>?,
            anchorId: Long?,
            anchorY: Float,
            anchorRelY: Float,
            anchorGen: Int?,
            updateSticky: Boolean,
            skipResidualCorrection: Boolean = false,
            ghost: PinchGhostSnapshot? = null
        ) {
            settleJob?.cancel()
            clearGhost()
            val reduced = latestReduceMotion
            if (!reduced && ghost != null) {
                ghostSnapshot = ghost
                startedGhostId.intValue = -1
            }
            activeSettle = if (reduced) null else spec
            startedSettleId.intValue = -1
            settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    if (scrollTarget != null) {
                        grid.scrollToItem(scrollTarget.first, scrollTarget.second)
                        // 第 1 帧等待 Recomposition 切换到新列数；若旧列 remeasure 静默规范化改写了首行，在新列下立刻重设
                        withFrameNanos { }
                        if (album.pinching || (!reduced && activeSettle?.id != spec.id)) return@launch
                        if (
                            grid.firstVisibleItemIndex != scrollTarget.first ||
                            abs(grid.firstVisibleItemScrollOffset - scrollTarget.second) > 2
                        ) {
                            grid.scrollToItem(scrollTarget.first, scrollTarget.second)
                        }
                        // 再等 1 帧确保新列 LazyGrid 已完成 Traversal 测量，避免读到上一帧旧布局
                        withFrameNanos { }
                        if (album.pinching || (!reduced && activeSettle?.id != spec.id)) return@launch
                        if (
                            skipResidualCorrection &&
                            (
                                grid.firstVisibleItemIndex != scrollTarget.first ||
                                    abs(grid.firstVisibleItemScrollOffset - scrollTarget.second) > 2
                                )
                        ) {
                            grid.scrollToItem(scrollTarget.first, scrollTarget.second)
                            withFrameNanos { }
                            if (album.pinching || (!reduced && activeSettle?.id != spec.id)) return@launch
                        }
                        resolveHeadingHeightPx()
                        var adjusted = false
                        if (!skipResidualCorrection && anchorId != null) {
                            val settled = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchorId }
                            if (settled != null) {
                                val realAnchorY = settled.offset.y + settled.size.height * anchorRelY
                                val residual = realAnchorY - anchorY
                                val clampedAtTop = scrollTarget.first == 0 && scrollTarget.second == 0 && residual < 0f
                                if (!clampedAtTop && abs(residual) > 2f && !grid.isScrollInProgress && !album.pinching) {
                                    grid.scrollBy(residual)
                                    adjusted = true
                                }
                            }
                        }
                        if (adjusted) {
                            withFrameNanos { }
                            if (album.pinching || (!reduced && activeSettle?.id != spec.id)) return@launch
                        }
                        if (updateSticky && !album.pinching && (reduced || activeSettle?.id == spec.id)) {
                            val cur = stickyAnchor
                            if (cur != null && cur.id == anchorId) {
                                stickyAnchor = cur.copy(
                                    settled = true,
                                    scrollIndex = grid.firstVisibleItemIndex,
                                    scrollOffset = grid.firstVisibleItemScrollOffset
                                )
                            }
                        }
                    }
                    if (reduced || album.pinching || activeSettle?.id != spec.id) return@launch
                    // 新网格测量校正完毕后，同帧同步起跑旧帧淡出与新网格沉降，消除“残影先走、底层冻结”的两段感
                    if (ghost != null && ghostSnapshot?.id == ghost.id) {
                        ghostJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            try {
                                ghostProgress.snapTo(0f)
                                startedGhostId.intValue = ghost.id
                                ghostProgress.animateTo(1f, tween(ghost.durationMs, easing = FastOutSlowInEasing))
                            } finally {
                                if (ghostSnapshot?.id == ghost.id) {
                                    ghostSnapshot = null
                                    startedGhostId.intValue = -1
                                }
                            }
                        }
                    }
                    settleProgress.snapTo(0f)
                    startedSettleId.intValue = spec.id
                    settleProgress.animateTo(1f, tween(spec.durationMs, easing = FastOutSlowInEasing))
                } finally {
                    if (activeSettle?.id == spec.id) {
                        activeSettle = null
                        startedSettleId.intValue = -1
                    }
                    if (ghost != null && ghostSnapshot?.id == ghost.id && startedGhostId.intValue != ghost.id) {
                        ghostSnapshot = null
                        startedGhostId.intValue = -1
                    }
                    if (anchorGen != null && album.zoomAnchor?.generation == anchorGen) {
                        album.zoomAnchor = null
                    }
                }
            }
        }

        // 处理来自设置弹窗（切布局 / 切紧凑预设）的锚点过渡；双指松手已同帧处理过则跳过
        LaunchedEffect(album.zoomAnchor) {
            val anchor = album.zoomAnchor ?: return@LaunchedEffect
            if (handledAnchorGen.intValue == anchor.generation) return@LaunchedEffect
            handledAnchorGen.intValue = anchor.generation
            stickyAnchor = null
            rotationTracker.anchor = null
            rotationTracker.pendingRestore = null
            clearGhost()

            val factor = latestLandscapeFactor
            val fromD = toDisplayDensity(if (anchor.fromDensity > 0f) anchor.fromDensity else album.density, factor)
            val toD = toDisplayDensity(album.density, factor)
            val zoomingIn = toD < fromD
            val layoutChanged = anchor.fromLayout != null && anchor.fromLayout != album.layout
            val crossedCols = latestBaseCols != toDisplayCols(if (anchor.fromDensity > 0f) anchor.fromDensity else album.density, factor)
            val startS = when {
                layoutChanged -> 0.96f
                crossedCols -> settleStartScale(fromD, toD)
                else -> if (zoomingIn) 0.975f else 1.025f
            }
            val startA = if (layoutChanged || crossedCols) 0.86f else 1f
            val durationMs = if (crossedCols) settleDurationMs(fromD, toD) else 145
            val targetMetrics = computeGridMetrics(latestMaxWidth, toD, latestBaseCols)
            val scrollTarget = if (anchor.pinTop) {
                0 to 0
            } else {
                computeScrollTargetForAnchor(
                    sections = latestSections,
                    grouped = latestGrouped,
                    isMosaic = latestIsMosaic,
                    flatMosaicCells = latestFlatMosaic,
                    groupedMosaicSections = latestGroupedMosaic,
                    baseCols = latestBaseCols,
                    targetId = anchor.id,
                    anchorY = anchor.targetY,
                    relativeY = anchor.relativeY,
                    tileHeight = targetMetrics.tileHeight,
                    gap = targetMetrics.gap,
                    dayHeadingPx = resolveHeadingHeightPx(),
                    density = latestDensityObj
                )
            }
            launchSettle(
                spec = SettleSpec(
                    id = ++settleSeq.intValue,
                    startScale = startS,
                    startAlpha = startA,
                    origin = if (anchor.pinTop) TransformOrigin(0.5f, 0f) else TransformOrigin.Center,
                    durationMs = durationMs
                ),
                scrollTarget = scrollTarget,
                anchorId = if (anchor.pinTop) null else anchor.id,
                anchorY = anchor.targetY,
                anchorRelY = anchor.relativeY,
                anchorGen = anchor.generation,
                updateSticky = false,
                skipResidualCorrection = anchor.pinTop
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .albumEdgeRailGesture(
                    enabled = rail && !album.pinching,
                    count = sections.size,
                    state = railState,
                    topPad = 10.dp,
                    bottomPad = railBottomPad,
                    onSeek = onSeekDay
                )
        ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(spanCols),
            state = grid,
            userScrollEnabled = !album.pinching && !railState.dragging,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    val rootPos = it.positionInRoot()
                    gridTop = rootPos.y
                    album.gridRootLeftPx = rootPos.x - album.timelineTranslationX
                    album.gridRootTopPx = rootPos.y
                }
                .photoSweep(grid, effectivePad, state.shots, selectionMode, selectedIds, onSelectionChange)
                .pointerInput(album, grid) {
                    val reanchorRadiusPx = 56.dp.toPx()
                    val minSpanPx = 24.dp.toPx()
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var multi = false
                        var baseDensity = album.density
                        var liveDensity = album.density
                        var pairIdA: PointerId? = null
                        var pairIdB: PointerId? = null
                        var pairBaseDensity = album.density
                        var pairStartSpan = 0f
                        var lastNotchedCols = latestBaseCols
                        var anchorId: Long? = null
                        var anchorRelY = 0.5f
                        var anchorY = size.height / 2f
                        var initialOriginX = 0.5f
                        var initialOriginY = 0.5f
                        var reusedSticky = false

                        fun updateVisualForLiveDensity() {
                            val factor = latestLandscapeFactor
                            val baseDisplay = toDisplayDensity(baseDensity, factor)
                            val liveDisplay = toDisplayDensity(liveDensity, factor)
                            val visualScale = pinchVisualScale(baseDisplay, liveDisplay)
                            liveScale.floatValue = visualScale
                            val ox = if (visualScale < 1f) {
                                val shrinkT = ((1f - visualScale) / 0.22f).coerceIn(0f, 1f)
                                initialOriginX + (0.5f - initialOriginX) * shrinkT
                            } else {
                                initialOriginX
                            }
                            liveOrigin.value = TransformOrigin(ox, initialOriginY)

                            val notched = toDisplayCols(liveDensity, factor)
                            if (
                                notched != lastNotchedCols &&
                                abs(liveDisplay - (notched - 0.5f)) > 0.06f &&
                                abs(liveDisplay - (notched + 0.5f)) > 0.06f
                            ) {
                                lastNotchedCols = notched
                                latestHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }

                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = event.changes.filter { it.pressed }

                                if (!multi && pressed.size >= 2) {
                                    val centroid = Offset(
                                        pressed.sumOf { it.position.x.toDouble() }.toFloat() / pressed.size,
                                        pressed.sumOf { it.position.y.toDouble() }.toFloat() / pressed.size
                                    )
                                    multi = true
                                    album.pinching = true
                                    rotationTracker.anchor = null
                                    rotationTracker.pendingRestore = null
                                    settleJob?.cancel()
                                    clearGhost()
                                    activeSettle = null
                                    startedSettleId.intValue = -1
                                    album.zoomAnchor = null
                                    baseDensity = album.density
                                    liveDensity = album.density
                                    pairBaseDensity = baseDensity
                                    pairIdA = null
                                    pairIdB = null
                                    pairStartSpan = 0f
                                    lastNotchedCols = latestBaseCols
                                    liveScale.floatValue = 1f
                                    resolveHeadingHeightPx()

                                    val curSticky = latestStickyAnchor
                                    val shotCount = latestShots.size
                                    val headId = latestShots.firstOrNull()?.id
                                    val canReuse = curSticky != null &&
                                        curSticky.shotCount == shotCount &&
                                        curSticky.firstShotId == headId &&
                                        curSticky.layout == album.layout &&
                                        curSticky.grouped == latestGrouped &&
                                        (centroid - curSticky.centroid).getDistance() <= reanchorRadiusPx &&
                                        (
                                            !curSticky.settled ||
                                                (
                                                    grid.firstVisibleItemIndex == curSticky.scrollIndex &&
                                                        abs(grid.firstVisibleItemScrollOffset - curSticky.scrollOffset) <= 24
                                                    )
                                            )

                                    if (canReuse && curSticky != null) {
                                        reusedSticky = true
                                        anchorId = curSticky.id
                                        anchorY = curSticky.anchorY
                                        anchorRelY = curSticky.relativeY
                                        stickyAnchor = curSticky.copy(settled = false)
                                    } else {
                                        reusedSticky = false
                                        val curPadPx = latestStartPadPx
                                        val itemsInfo = grid.layoutInfo.visibleItemsInfo
                                        // 优先按点到图块矩形边界的最短距离命中，落在行缝/列缝时仍稳选紧邻图块
                                        val hit = itemsInfo
                                            .filter { it.key is Long }
                                            .minByOrNull { item ->
                                                val left = item.offset.x + curPadPx
                                                val right = left + item.size.width
                                                val top = item.offset.y.toFloat()
                                                val bottom = top + item.size.height
                                                val dx = centroid.x.coerceIn(left, right) - centroid.x
                                                val dy = centroid.y.coerceIn(top, bottom) - centroid.y
                                                dx * dx + dy * dy
                                            }
                                        anchorId = hit?.key as? Long
                                        if (hit != null && hit.size.height > 0) {
                                            val top = hit.offset.y.toFloat()
                                            val bottom = top + hit.size.height
                                            val clampedY = centroid.y.coerceIn(top, bottom)
                                            anchorY = clampedY
                                            anchorRelY = ((clampedY - top) / hit.size.height).coerceIn(0f, 1f)
                                        } else {
                                            anchorY = centroid.y
                                            anchorRelY = 0.5f
                                        }
                                        val originFirstKey = itemsInfo.firstOrNull { it.key is Long }?.key as? Long
                                        stickyAnchor = anchorId?.let { id ->
                                            StickyZoomAnchor(
                                                id = id,
                                                anchorY = anchorY,
                                                relativeY = anchorRelY,
                                                centroid = centroid,
                                                originDensity = baseDensity,
                                                originColumns = latestBaseCols,
                                                originScrollIndex = grid.firstVisibleItemIndex,
                                                originScrollOffset = grid.firstVisibleItemScrollOffset,
                                                originFirstKey = originFirstKey,
                                                settled = false,
                                                scrollIndex = grid.firstVisibleItemIndex,
                                                scrollOffset = grid.firstVisibleItemScrollOffset,
                                                shotCount = shotCount,
                                                firstShotId = headId,
                                                layout = album.layout,
                                                grouped = latestGrouped
                                            )
                                        }
                                    }

                                    initialOriginX = (centroid.x / size.width.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                                    initialOriginY = (centroid.y / size.height.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                                    liveOrigin.value = TransformOrigin(initialOriginX, initialOriginY)
                                }

                                if (multi) {
                                    // 以同一对手指 ID 的绝对起始距离算总倍率，并纳入 ACTION_POINTER_UP 当帧最终双指坐标
                                    val idA = pairIdA
                                    val idB = pairIdB
                                    if (idA != null && idB != null) {
                                        val changeA = event.changes.firstOrNull { it.id == idA }
                                        val changeB = event.changes.firstOrNull { it.id == idB }
                                        val validA = changeA != null && (changeA.pressed || changeA.previousPressed)
                                        val validB = changeB != null && (changeB.pressed || changeB.previousPressed)
                                        if (validA && validB && changeA != null && changeB != null) {
                                            val currentSpan = (changeA.position - changeB.position).getDistance()
                                            if (pairStartSpan >= minSpanPx && currentSpan >= minSpanPx * 0.45f) {
                                                val spanDelta = abs(currentSpan - pairStartSpan)
                                                if (spanDelta >= 1.5f || abs(liveDensity - pairBaseDensity) > 0.0005f) {
                                                    val totalZoom = (currentSpan / pairStartSpan).coerceIn(0.20f, 5.0f)
                                                    liveDensity = (pairBaseDensity / totalZoom).coerceIn(2f, 8f)
                                                    updateVisualForLiveDensity()
                                                }
                                            }
                                        }
                                        // 任一原配对指抬起后，若有其他两指仍在屏则无缝重锚到新配对，否则释放等待
                                        if (changeA == null || !changeA.pressed || changeB == null || !changeB.pressed) {
                                            if (pressed.size >= 2) {
                                                val span = (pressed[0].position - pressed[1].position).getDistance()
                                                if (span >= minSpanPx) {
                                                    pairIdA = pressed[0].id
                                                    pairIdB = pressed[1].id
                                                    pairBaseDensity = liveDensity
                                                    pairStartSpan = span
                                                } else {
                                                    pairIdA = null
                                                    pairIdB = null
                                                    pairStartSpan = 0f
                                                }
                                            } else {
                                                pairIdA = null
                                                pairIdB = null
                                                pairStartSpan = 0f
                                            }
                                        }
                                    } else if (pressed.size >= 2) {
                                        val span = (pressed[0].position - pressed[1].position).getDistance()
                                        if (span >= minSpanPx) {
                                            pairIdA = pressed[0].id
                                            pairIdB = pressed[1].id
                                            pairBaseDensity = liveDensity
                                            pairStartSpan = span
                                        }
                                    }

                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            if (multi) {
                                val finalVisualScale = liveScale.floatValue
                                val finalOrigin = liveOrigin.value
                                val finalDensity = liveDensity.coerceIn(2f, 8f)
                                val changed = abs(finalDensity - baseDensity) > 0.004f
                                liveScale.floatValue = 1f
                                album.pinching = false

                                if (changed) {
                                    val factor = latestLandscapeFactor
                                    val oldDisplayD = toDisplayDensity(baseDensity, factor)
                                    val newDisplayD = toDisplayDensity(finalDensity, factor)
                                    val oldCols = toDisplayCols(baseDensity, factor)
                                    val newCols = toDisplayCols(finalDensity, factor)
                                    val crossedCols = newCols != oldCols
                                    val oldMetrics = computeGridMetrics(latestMaxWidth, oldDisplayD, oldCols)
                                    val newMetrics = computeGridMetrics(latestMaxWidth, newDisplayD, newCols)

                                    val startScale: Float
                                    val startAlpha: Float
                                    val durationMs: Int
                                    val settleOrigin: TransformOrigin
                                    var snapshot: PinchGhostSnapshot? = null
                                    if (crossedCols) {
                                        val zoomingIn = newDisplayD < oldDisplayD
                                        val ghostDuration = if (zoomingIn) 105 else 120
                                        val ghostEndScale = if (zoomingIn) {
                                            (finalVisualScale * 1.06f).coerceAtMost(1.52f)
                                        } else {
                                            (finalVisualScale * 0.93f).coerceAtLeast(0.72f)
                                        }
                                        snapshot = capturePinchGhostSnapshot(
                                            id = ++settleSeq.intValue,
                                            grid = grid,
                                            sections = latestSections,
                                            shots = latestShots,
                                            grouped = latestGrouped,
                                            session = latestSession,
                                            cache = cache,
                                            oldCols = oldCols,
                                            startPadPx = latestStartPadPx,
                                            density = latestDensityObj,
                                            startScale = finalVisualScale,
                                            endScale = ghostEndScale,
                                            origin = finalOrigin,
                                            durationMs = ghostDuration
                                        )
                                        // 有旧帧淡出覆盖时底层新网格保持 alpha=1 彻底防闪白，并用更柔和的落位尺度承接
                                        startScale = if (snapshot != null) {
                                            settleStartScaleWithGhost(oldDisplayD, newDisplayD)
                                        } else {
                                            settleStartScale(oldDisplayD, newDisplayD)
                                        }
                                        startAlpha = if (snapshot != null) 1f else 0.84f
                                        durationMs = settleDurationMs(oldDisplayD, newDisplayD)
                                        settleOrigin = TransformOrigin(
                                            (initialOriginX * 0.45f + 0.275f).coerceIn(0.22f, 0.78f),
                                            initialOriginY
                                        )
                                    } else {
                                        startScale = (finalVisualScale * (oldMetrics.tileHeight.value / newMetrics.tileHeight.value.coerceAtLeast(1f)))
                                            .coerceIn(0.94f, 1.06f)
                                        startAlpha = 1f
                                        durationMs = 115
                                        settleOrigin = finalOrigin
                                    }

                                    val activeSticky = stickyAnchor
                                    val returningToOrigin = reusedSticky &&
                                        activeSticky != null &&
                                        activeSticky.originColumns == newCols &&
                                        abs(finalDensity - activeSticky.originDensity) <= 0.03f &&
                                        (activeSticky.originFirstKey == null ||
                                            latestShots.getOrNull(activeSticky.originScrollIndex)?.id == activeSticky.originFirstKey ||
                                            latestGrouped)

                                    val scrollTarget = if (returningToOrigin && activeSticky != null) {
                                        activeSticky.originScrollIndex to activeSticky.originScrollOffset
                                    } else {
                                        val targetFlatMosaic = if (latestIsMosaic && !latestGrouped) {
                                            if (crossedCols) buildMosaicCells(latestShots, newCols) else latestFlatMosaic
                                        } else {
                                            emptyList()
                                        }
                                        val targetGroupedMosaic = if (latestIsMosaic && latestGrouped) {
                                            if (crossedCols) latestSections.map { buildMosaicCells(it.shots, newCols) } else latestGroupedMosaic
                                        } else {
                                            emptyList()
                                        }
                                        anchorId?.let { id ->
                                            computeScrollTargetForAnchor(
                                                sections = latestSections,
                                                grouped = latestGrouped,
                                                isMosaic = latestIsMosaic,
                                                flatMosaicCells = targetFlatMosaic,
                                                groupedMosaicSections = targetGroupedMosaic,
                                                baseCols = newCols,
                                                targetId = id,
                                                anchorY = anchorY,
                                                relativeY = anchorRelY,
                                                tileHeight = newMetrics.tileHeight,
                                                gap = newMetrics.gap,
                                                dayHeadingPx = resolveHeadingHeightPx(),
                                                density = latestDensityObj
                                            )
                                        }
                                    }

                                    album.commitDensity(
                                        targetDensity = finalDensity,
                                        anchorId = anchorId,
                                        targetY = anchorY,
                                        relativeY = anchorRelY,
                                        persist = true
                                    )
                                    val gen = album.zoomAnchor?.generation
                                    if (gen != null) handledAnchorGen.intValue = gen

                                    launchSettle(
                                        spec = SettleSpec(
                                            id = ++settleSeq.intValue,
                                            startScale = startScale,
                                            startAlpha = startAlpha,
                                            origin = settleOrigin,
                                            durationMs = durationMs
                                        ),
                                        scrollTarget = scrollTarget,
                                        anchorId = anchorId,
                                        anchorY = anchorY,
                                        anchorRelY = anchorRelY,
                                        anchorGen = gen,
                                        updateSticky = true,
                                        skipResidualCorrection = returningToOrigin,
                                        ghost = snapshot
                                    )
                                } else {
                                    if (!reusedSticky) {
                                        stickyAnchor = null
                                    } else {
                                        stickyAnchor = stickyAnchor?.copy(
                                            settled = true,
                                            scrollIndex = grid.firstVisibleItemIndex,
                                            scrollOffset = grid.firstVisibleItemScrollOffset
                                        )
                                    }
                                    if (abs(finalVisualScale - 1f) > 0.002f) {
                                        launchSettle(
                                            spec = SettleSpec(
                                                id = ++settleSeq.intValue,
                                                startScale = finalVisualScale,
                                                startAlpha = 1f,
                                                origin = finalOrigin,
                                                durationMs = 110
                                            ),
                                            scrollTarget = null,
                                            anchorId = null,
                                            anchorY = anchorY,
                                            anchorRelY = anchorRelY,
                                            anchorGen = null,
                                            updateSticky = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                .graphicsLayer {
                    if (album.pinching) {
                        val s = liveScale.floatValue
                        if (abs(s - 1f) > 0.0005f) {
                            transformOrigin = liveOrigin.value
                            scaleX = s
                            scaleY = s
                        }
                    } else {
                        val spec = activeSettle
                        if (spec != null) {
                            val t = if (startedSettleId.intValue == spec.id) settleProgress.value else 0f
                            val s = spec.startScale + (1f - spec.startScale) * t
                            val a = spec.startAlpha + (1f - spec.startAlpha) * t
                            transformOrigin = spec.origin
                            scaleX = s
                            scaleY = s
                            alpha = a
                        }
                    }
                },
            contentPadding = PaddingValues(
                start = effectivePad,
                end = effectivePad,
                bottom = gridBottomPad
            ),
            horizontalArrangement = Arrangement.spacedBy(effectiveGap),
            verticalArrangement = Arrangement.spacedBy(effectiveGap)
        ) {
            if (isMosaic && !grouped) {
                val dense = density > 3.4f || (effectiveCols == 3 && !singleDay)
                items(
                    items = flatMosaicCells,
                    key = { it.shot.id },
                    span = { GridItemSpan(it.span) },
                    contentType = { "shot" }
                ) { cell ->
                    val shot = cell.shot
                    val rowH = (tileHeight * cell.heightFactor).coerceAtLeast(36.dp)
                    PhotoGridTile(
                        session = state.session,
                        shot = shot,
                        saved = shot.cover.id in state.saved,
                        rawSaved = shot.companionRaw?.id in state.saved,
                        dense = dense && cell.span <= 2,
                        columns = effectiveCols,
                        selectionMode = selectionMode,
                        selected = shot.id in selectedIds,
                        cache = cache,
                        actions = actions,
                        tileHeight = rowH,
                        onClick = {
                            if (selectionMode) onToggleSelect(shot.id)
                            else onOpenPhoto(shot.id, tilePivot(grid, shot.id, gridTop, startPadPx))
                        },
                        onLongClick = {
                            if (selectionMode) onToggleSelect(shot.id) else onEnterSelection(shot.id)
                        }
                    )
                }
            } else {
                sections.forEachIndexed { sIdx, group ->
                    val dense = density > 3.4f || (effectiveCols == 3 && !singleDay && (!grouped || group.date != today))
                    if (grouped) {
                        item(key = "day_${group.date}", span = { GridItemSpan(spanCols) }, contentType = "date") {
                            val all = selectionMode && group.shots.all { it.id in selectedIds }
                            val focusDate = if (!selectionMode && !singleDay) group.date else null
                            DayHeading(
                                section = group,
                                today = today,
                                yesterday = yesterday,
                                all = all,
                                onOpenDay = focusDate?.let { d -> { album.focus(d) } },
                                toggle = { onToggleSection(group.shots.mapTo(linkedSetOf()) { it.id }) }
                            )
                        }
                    }
                    if (isMosaic) {
                        val cells = groupedMosaicSections.getOrElse(sIdx) { emptyList() }
                        items(
                            items = cells,
                            key = { it.shot.id },
                            span = { GridItemSpan(it.span) },
                            contentType = { "shot" }
                        ) { cell ->
                            val shot = cell.shot
                            val rowH = (tileHeight * cell.heightFactor).coerceAtLeast(36.dp)
                            PhotoGridTile(
                                session = state.session,
                                shot = shot,
                                saved = shot.cover.id in state.saved,
                                rawSaved = shot.companionRaw?.id in state.saved,
                                dense = dense && cell.span <= 2,
                                columns = effectiveCols,
                                selectionMode = selectionMode,
                                selected = shot.id in selectedIds,
                                cache = cache,
                                actions = actions,
                                tileHeight = rowH,
                                onClick = {
                                    if (selectionMode) onToggleSelect(shot.id)
                                    else onOpenPhoto(shot.id, tilePivot(grid, shot.id, gridTop, startPadPx))
                                },
                                onLongClick = {
                                    if (selectionMode) onToggleSelect(shot.id) else onEnterSelection(shot.id)
                                }
                            )
                        }
                    } else {
                        items(
                            items = group.shots,
                            key = { it.id },
                            contentType = { "shot" }
                        ) { shot ->
                            PhotoGridTile(
                                session = state.session,
                                shot = shot,
                                saved = shot.cover.id in state.saved,
                                rawSaved = shot.companionRaw?.id in state.saved,
                                dense = dense,
                                columns = effectiveCols,
                                selectionMode = selectionMode,
                                selected = shot.id in selectedIds,
                                cache = cache,
                                actions = actions,
                                tileHeight = tileHeight,
                                onClick = {
                                    if (selectionMode) onToggleSelect(shot.id)
                                    else onOpenPhoto(shot.id, tilePivot(grid, shot.id, gridTop, startPadPx))
                                },
                                onLongClick = {
                                    if (selectionMode) onToggleSelect(shot.id) else onEnterSelection(shot.id)
                                }
                            )
                        }
                    }
                }
            }
        }

        val currentGhost = ghostSnapshot
        if (currentGhost != null && !album.pinching) {
            PinchGhostOverlay(
                snapshot = currentGhost,
                progress = { if (startedGhostId.intValue == currentGhost.id) ghostProgress.value else 0f },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (rail) {
            DayScrubber(
                grid = grid,
                days = sections,
                railState = railState,
                onSeekDay = onSeekDay,
                chosenDay = chosenDay,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = 10.dp, bottom = railBottomPad)
                    .fillMaxHeight()
            )
        }
        }
    }
}

private fun toDisplayDensity(baseDensity: Float, landscapeFactor: Float): Float =
    if (landscapeFactor > 1.01f) (baseDensity * landscapeFactor).coerceIn(3f, 12f) else baseDensity

private fun toDisplayCols(baseDensity: Float, landscapeFactor: Float): Int =
    toDisplayDensity(baseDensity, landscapeFactor).roundToInt().coerceIn(if (landscapeFactor > 1.01f) 3 else 2, 12)

private fun pinchVisualScale(baseDensity: Float, liveDensity: Float): Float {
    val rawRatio = baseDensity / liveDensity.coerceAtLeast(1f)
    return if (rawRatio >= 1f) {
        val excess = rawRatio - 1f
        1f + (excess / (1f + excess * 0.62f)).coerceAtMost(0.46f)
    } else {
        val shrink = 1f - rawRatio
        1f - (shrink / (1f + shrink * 1.45f)).coerceAtMost(0.24f)
    }
}

private fun settleStartScale(fromDensity: Float, toDensity: Float): Float {
    val ratio = toDensity / fromDensity.coerceAtLeast(1f)
    return if (ratio >= 1f) {
        val span = (ratio - 1f).coerceIn(0f, 1.5f)
        1f + (0.06f + span * 0.12f).coerceAtMost(0.22f)
    } else {
        val span = ((1f / ratio.coerceAtLeast(0.2f)) - 1f).coerceIn(0f, 1.5f)
        1f - (0.05f + span * 0.08f).coerceAtMost(0.14f)
    }
}

private fun settleStartScaleWithGhost(fromDensity: Float, toDensity: Float): Float {
    val ratio = toDensity / fromDensity.coerceAtLeast(1f)
    return if (ratio >= 1f) {
        val span = (ratio - 1f).coerceIn(0f, 1.5f)
        1f + (0.05f + span * 0.07f).coerceAtMost(0.14f)
    } else {
        val span = ((1f / ratio.coerceAtLeast(0.2f)) - 1f).coerceIn(0f, 1.5f)
        1f - (0.04f + span * 0.06f).coerceAtMost(0.10f)
    }
}

private fun settleDurationMs(fromDensity: Float, toDensity: Float): Int {
    val jump = abs(toDensity - fromDensity)
    return (150 + (jump * 20f).roundToInt()).coerceIn(150, 215)
}

private data class ContinuousGridMetrics(
    val pad: Dp,
    val gap: Dp,
    val tileHeight: Dp
)

private fun computeGridMetrics(maxWidth: Dp, density: Float, baseCols: Int): ContinuousGridMetrics {
    val compactT = ((density - 4f) / 1f).coerceIn(0f, 1f)
    val refPad = lerp(8.dp, 4.dp, compactT)
    val refGap = lerp(4.dp, 2.dp, compactT)
    val continuousTile = (((maxWidth - refPad * 2) - refGap * (density - 1f)) / density).coerceAtLeast(24.dp)

    val delta = density - baseCols.toFloat()
    val effectivePad: Dp
    val effectiveGap: Dp
    if (delta < 0f) {
        val expandT = (-delta / 0.5f).coerceIn(0f, 1f)
        val minPad = if (baseCols >= 5) 1.dp else 1.5.dp
        val minGap = if (baseCols >= 5) 1.dp else 1.5.dp
        effectivePad = lerp(refPad, minPad, expandT)
        effectiveGap = lerp(refGap, minGap, expandT)
    } else if (delta > 0f) {
        val wantReduce = ((maxWidth - refPad * 2 - refGap * (baseCols - 1)) - continuousTile * baseCols)
            .coerceAtLeast(0.dp)
        val extraPad = (wantReduce * 0.42f).coerceAtMost(14.dp)
        val extraGap = ((wantReduce * 0.16f) / (baseCols - 1).coerceAtLeast(1)).coerceAtMost(1.5.dp)
        effectivePad = refPad + extraPad
        effectiveGap = refGap + extraGap
    } else {
        effectivePad = refPad
        effectiveGap = refGap
    }
    return ContinuousGridMetrics(effectivePad, effectiveGap, continuousTile)
}

private data class GridRowSpan(
    val firstItemIndex: Int,
    val topY: Int,
    val height: Int
)

/**
 * 与 Compose 布局引擎一致使用 roundToPx() 确定性计算使目标照片精确停在 anchorY 处
 * 所需的视口首项与严格非负滚动偏移，避免负偏移跳顶与多帧校正闪跳。
 */
private fun computeScrollTargetForAnchor(
    sections: List<PhotoDay>,
    grouped: Boolean,
    isMosaic: Boolean,
    flatMosaicCells: List<MosaicCell>,
    groupedMosaicSections: List<List<MosaicCell>>,
    baseCols: Int,
    targetId: Long,
    anchorY: Float,
    relativeY: Float,
    tileHeight: Dp,
    gap: Dp,
    dayHeadingPx: Int,
    density: Density
): Pair<Int, Int>? {
    val safeCols = baseCols.coerceIn(2, 12)
    val rel = relativeY.coerceIn(0f, 1f)
    val tilePx = with(density) { tileHeight.roundToPx() }.coerceAtLeast(1)
    val gapPx = with(density) { gap.roundToPx() }.coerceAtLeast(0)
    val headingPx = dayHeadingPx.coerceAtLeast(1)

    if (!grouped && !isMosaic) {
        var targetIndex = -1
        var cursor = 0
        for (part in sections) {
            val local = part.shots.indexOfFirst { it.id == targetId }
            if (local >= 0) {
                targetIndex = cursor + local
                break
            }
            cursor += part.shots.size
        }
        if (targetIndex < 0) return null
        val rowStep = (tilePx + gapPx).coerceAtLeast(1)
        val row = targetIndex / safeCols
        val targetYInList = row * rowStep + tilePx * rel
        val desiredTop = (targetYInList - anchorY).coerceAtLeast(0f)
        val topRow = (desiredTop / rowStep).toInt().coerceAtLeast(0)
        val topOffset = (desiredTop - topRow * rowStep).roundToInt().coerceAtLeast(0)
        return (topRow * safeCols) to topOffset
    }

    val rows = ArrayList<GridRowSpan>(64)
    var y = 0

    fun resolveFromTarget(targetRowTop: Int, targetRowH: Int): Pair<Int, Int> {
        val desiredTop = (targetRowTop + targetRowH * rel - anchorY).coerceAtLeast(0f)
        val desiredTopInt = desiredTop.roundToInt()
        var chosen = rows.firstOrNull() ?: return 0 to 0
        for (i in rows.lastIndex downTo 0) {
            if (rows[i].topY <= desiredTopInt) {
                chosen = rows[i]
                break
            }
        }
        return chosen.firstItemIndex to (desiredTop - chosen.topY).roundToInt().coerceAtLeast(0)
    }

    if (isMosaic && !grouped) {
        val spanCols = mosaicSpanCols(safeCols)
        var i = 0
        while (i < flatMosaicCells.size) {
            val rowFirst = i
            var usedSpan = 0
            val rowH = with(density) { (tileHeight * flatMosaicCells[i].heightFactor).coerceAtLeast(36.dp).roundToPx() }
                .coerceAtLeast(1)
            var hit = false
            while (i < flatMosaicCells.size) {
                val cell = flatMosaicCells[i]
                if (usedSpan > 0 && usedSpan + cell.span > spanCols) break
                if (cell.shot.id == targetId) hit = true
                usedSpan += cell.span
                i++
                if (usedSpan >= spanCols) break
            }
            rows.add(GridRowSpan(rowFirst, y, rowH))
            if (hit) return resolveFromTarget(y, rowH)
            y += rowH + gapPx
        }
        return null
    }

    val spanCols = mosaicSpanCols(safeCols)
    sections.forEachIndexed { sIdx, part ->
        val headerIdx = part.index
        if (grouped) {
            rows.add(GridRowSpan(headerIdx, y, headingPx))
            y += headingPx + gapPx
        }
        val firstShotIdx = headerIdx + if (grouped) 1 else 0
        if (isMosaic) {
            val cells = groupedMosaicSections.getOrElse(sIdx) { emptyList() }
            var i = 0
            while (i < cells.size) {
                val rowFirst = firstShotIdx + i
                var usedSpan = 0
                val rowH = with(density) { (tileHeight * cells[i].heightFactor).coerceAtLeast(36.dp).roundToPx() }
                    .coerceAtLeast(1)
                var hit = false
                while (i < cells.size) {
                    val cell = cells[i]
                    if (usedSpan > 0 && usedSpan + cell.span > spanCols) break
                    if (cell.shot.id == targetId) hit = true
                    usedSpan += cell.span
                    i++
                    if (usedSpan >= spanCols) break
                }
                rows.add(GridRowSpan(rowFirst, y, rowH))
                if (hit) return resolveFromTarget(y, rowH)
                y += rowH + gapPx
            }
        } else {
            val shots = part.shots
            var i = 0
            while (i < shots.size) {
                val end = (i + safeCols).coerceAtMost(shots.size)
                var hit = false
                for (k in i until end) {
                    if (shots[k].id == targetId) {
                        hit = true
                        break
                    }
                }
                rows.add(GridRowSpan(firstShotIdx + i, y, tilePx))
                if (hit) return resolveFromTarget(y, tilePx)
                y += tilePx + gapPx
                i = end
            }
        }
    }
    return null
}

private fun tilePivot(grid: LazyGridState, shotId: Long, gridTop: Float, startPadPx: Float): TransformOrigin {
    val info = grid.layoutInfo
    val tile = info.visibleItemsInfo.firstOrNull { it.key == shotId } ?: return TransformOrigin.Center
    return TransformOrigin(
        ((tile.offset.x + startPadPx + tile.size.width / 2f) / info.viewportSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
        ((gridTop + tile.offset.y + tile.size.height / 2f) /
            (info.viewportSize.height + gridTop).coerceAtLeast(1f)).coerceIn(0f, 1f)
    )
}

@Composable
private fun DayHeading(
    section: PhotoDay,
    today: LocalDate,
    yesterday: LocalDate,
    all: Boolean,
    onOpenDay: (() -> Unit)?,
    toggle: () -> Unit
) {
    val date = section.date
    val title = when (date) {
        null -> "日期未知"
        today -> "今天"
        yesterday -> "昨天"
        else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 3.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val headerModifier = Modifier
            .weight(1f)
            .heightIn(min = 37.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (onOpenDay != null) {
                    Modifier.clickable(role = Role.Button, onClick = onOpenDay)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
        Row(
            modifier = headerModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    title, color = RollPalette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (onOpenDay != null) {
                    RollIcons.ChevronRight(color = RollPalette.InkMuted, size = 12.dp)
                }
            }
            Text("${section.shots.size} 张", color = RollPalette.InkSecondary, fontSize = 12.sp)
        }
        SelectGroup(if (date == null) "本组" else "当天", all, toggle)
    }
}

@Composable
internal fun SelectGroup(scope: String, all: Boolean, toggle: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 37.dp)
            .clip(CircleShape)
            .semantics { contentDescription = (if (all) "取消" else "全选") + scope }
            .clickable(role = Role.Button, onClick = toggle),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (all) "取消全选" else "全选",
            color = if (all) RollPalette.OnDark else RollPalette.Accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier
                .background(if (all) RollPalette.Accent else RollPalette.AccentSoft, CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}
