package studio.rollport.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.Shot
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

private val WeekdayLabels = listOf("一", "二", "三", "四", "五", "六", "日")
private val StackCardShape = RoundedCornerShape(5.5.dp)
private val StripCardShape = RoundedCornerShape(8.dp)
private val SheetTopTint = Color(0xE8FBF9F4)
private val SheetBottomTint = Color(0xD4EFEAE0)
private val SheetRimTint = Color(0x4CD4CFC2)
private val SheetGlowTint = Color(0xCCFFFFFF)
private val SheetSoftHalo = Color(0x101A1815)
private val StackShadowTint = Color(0x1E1A1A18)
private val StackBorderTint = Color(0x94D4CFC2)
private val HandleAccentTint = Color(0xFFC66842)

private enum class MonthSlideAxis { HORIZONTAL, VERTICAL }

private data class FanPose(
    val widthFraction: Float,
    val offsetXFraction: Float,
    val offsetYFraction: Float,
    val rotation: Float,
    val liftXFraction: Float,
    val liftYFraction: Float,
    val liftRotation: Float
)

private val SingleFanPoses = listOf(
    FanPose(
        widthFraction = 0.78f,
        offsetXFraction = 0f,
        offsetYFraction = 0f,
        rotation = 0f,
        liftXFraction = 0f,
        liftYFraction = -0.10f,
        liftRotation = 0f
    )
)

private val TwoFanPoses = listOf(
    FanPose(
        widthFraction = 0.48f,
        offsetXFraction = -0.21f,
        offsetYFraction = 0.035f,
        rotation = -12f,
        liftXFraction = -0.05f,
        liftYFraction = -0.03f,
        liftRotation = -4f
    ),
    FanPose(
        widthFraction = 0.50f,
        offsetXFraction = 0.19f,
        offsetYFraction = -0.035f,
        rotation = 9f,
        liftXFraction = 0.03f,
        liftYFraction = -0.09f,
        liftRotation = 2f
    )
)

private val ThreeFanPoses = listOf(
    FanPose(
        widthFraction = 0.46f,
        offsetXFraction = -0.215f,
        offsetYFraction = 0.045f,
        rotation = -12.5f,
        liftXFraction = -0.055f,
        liftYFraction = -0.025f,
        liftRotation = -4.5f
    ),
    FanPose(
        widthFraction = 0.46f,
        offsetXFraction = 0.215f,
        offsetYFraction = 0.045f,
        rotation = 12.5f,
        liftXFraction = 0.055f,
        liftYFraction = -0.025f,
        liftRotation = 4.5f
    ),
    FanPose(
        widthFraction = 0.50f,
        offsetXFraction = 0f,
        offsetYFraction = -0.055f,
        rotation = -1f,
        liftXFraction = 0f,
        liftYFraction = -0.10f,
        liftRotation = 1f
    )
)

@Composable
internal fun CalendarEntry(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    RollCircleIconButton(
        onClick = onClick,
        size = size,
        modifier = modifier.semantics { contentDescription = "拍摄日历" }
    ) {
        CalendarGlyph(color = RollPalette.Ink, size = if (size < 44.dp) 18.dp else 21.dp)
    }
}

@Composable
internal fun AlbumCalendar(
    state: RollState,
    cache: RollMediaCache,
    actions: RollActions,
    initialDate: LocalDate?,
    onDate: (LocalDate) -> Unit,
    onBack: () -> Unit,
    covers: Map<LocalDate, List<Shot>>,
    onMonth: (YearMonth) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    layout: AlbumLayout = AlbumLayout.GRID
) {
    var monthPickerOpen by remember { mutableStateOf(false) }
    var landscapeLayout by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val scope = rememberCoroutineScope()

    // 单一可拖拽、可反向、可随时中断的展开进度（0f=收起, 1f=半屏展开），仅在 Layout placement 与 draw 阶段读取
    val sheetProgress = remember { Animatable(0f).apply { updateBounds(0f, 1f) } }
    var sheetAnimJob by remember { mutableStateOf<Job?>(null) }
    val stripExpanded by remember { derivedStateOf { sheetProgress.value >= 0.5f } }

    fun cancelSheetAnimation() {
        sheetAnimJob?.cancel()
        sheetAnimJob = null
    }

    fun animateSheetTo(targetExpanded: Boolean, initialVelocityNorm: Float = 0f) {
        val target = if (targetExpanded) 1f else 0f
        val rawVel = if (initialVelocityNorm == 0f && sheetProgress.isRunning) {
            sheetProgress.velocity * 0.45f
        } else {
            initialVelocityNorm
        }
        val dist = target - sheetProgress.value
        val maxToward = (if (targetExpanded) 21.9f else 23.6f) * abs(dist)
        val clampedVel = when {
            dist > 0f -> rawVel.coerceIn(-4.8f, maxToward.coerceAtMost(6.0f))
            dist < 0f -> rawVel.coerceIn((-maxToward).coerceAtLeast(-6.0f), 4.8f)
            else -> 0f
        }
        sheetAnimJob?.cancel()
        if (latestReduceMotion) {
            sheetAnimJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                sheetProgress.snapTo(target)
            }
            return
        }
        sheetAnimJob = scope.launch {
            sheetProgress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 1f,
                    stiffness = if (targetExpanded) 480f else 560f,
                    visibilityThreshold = 0.002f
                ),
                initialVelocity = clampedVel
            )
        }
    }

    // 返回优先级：先收起月份选择 -> 竖屏时再收起展开的底部面板 -> 最后退出日历
    BackHandler {
        when {
            monthPickerOpen -> monthPickerOpen = false
            !landscapeLayout && (stripExpanded || sheetProgress.targetValue > 0.5f) -> animateSheetTo(false)
            else -> onBack()
        }
    }

    val today = remember { LocalDate.now() }

    val shotsByDate = remember(state.shots) {
        val grouped = LinkedHashMap<LocalDate, MutableList<Shot>>()
        for (shot in state.shots) {
            val date = shot.date ?: continue
            grouped.getOrPut(date) { ArrayList() }.add(shot)
        }
        grouped
    }

    val allActiveDates = remember(shotsByDate) {
        shotsByDate.keys.sorted()
    }

    val activeMonths = remember(allActiveDates) {
        allActiveDates
            .map { YearMonth.from(it) }
            .distinct()
            .sortedDescending()
    }

    var userNavigated by remember { mutableStateOf(false) }
    var displayMonth by remember(initialDate) {
        mutableStateOf(
            when {
                initialDate != null -> YearMonth.from(initialDate)
                activeMonths.isNotEmpty() -> activeMonths.first()
                else -> YearMonth.from(today)
            }
        )
    }
    var slideAxis by remember { mutableStateOf(MonthSlideAxis.HORIZONTAL) }
    var slideDir by remember { mutableIntStateOf(1) }

    // 通知后台提升当前可见月份的加载优先级
    LaunchedEffect(displayMonth) {
        onMonth(displayMonth)
    }

    // 首次打开时如果仍在读取目录，读出首个有片月后自动对齐一次
    LaunchedEffect(activeMonths, initialDate) {
        if (initialDate == null && !userNavigated && activeMonths.isNotEmpty()) {
            if (displayMonth !in activeMonths) {
                slideAxis = MonthSlideAxis.HORIZONTAL
                slideDir = if (activeMonths.first().isAfter(displayMonth)) 1 else -1
                displayMonth = activeMonths.first()
            }
        }
    }

    val monthShotsMap = remember(shotsByDate, displayMonth) {
        val map = HashMap<LocalDate, List<Shot>>()
        for ((date, list) in shotsByDate) {
            if (date.year == displayMonth.year && date.month == displayMonth.month) {
                map[date] = list
            }
        }
        map
    }
    val monthActiveDates = remember(monthShotsMap) {
        monthShotsMap.keys.sorted()
    }
    val monthShotCount = remember(monthShotsMap) {
        var total = 0
        for (list in monthShotsMap.values) total += list.size
        total
    }

    // 底部胶片带聚焦日期与换日方向（不以 displayMonth 为 reset key，支持跨月跳转保留精准目标日）
    var stripDate by remember(initialDate) {
        mutableStateOf<LocalDate?>(
            when {
                initialDate != null && initialDate in monthShotsMap -> initialDate
                monthActiveDates.isNotEmpty() -> monthActiveDates.last()
                else -> null
            }
        )
    }
    var stripDir by remember { mutableIntStateOf(1) }

    LaunchedEffect(displayMonth, monthActiveDates, initialDate) {
        val current = stripDate
        if (current == null || current !in monthShotsMap) {
            stripDate = when {
                initialDate != null && initialDate in monthShotsMap -> initialDate
                monthActiveDates.isNotEmpty() -> monthActiveDates.last()
                else -> null
            }
        }
        if (monthActiveDates.isEmpty() && (stripExpanded || sheetProgress.value > 0f)) {
            cancelSheetAnimation()
            sheetProgress.snapTo(0f)
        }
    }

    // 点日期短促展开/抬升再跳转，单一 Animatable 仅在 graphicsLayer 读取
    var openingDate by remember { mutableStateOf<LocalDate?>(null) }
    val openLift = remember { Animatable(0f) }

    val navigateToMonth: (YearMonth, MonthSlideAxis) -> Unit = { target, axis ->
        if (target != displayMonth && openingDate == null) {
            slideAxis = axis
            slideDir = if (target.isAfter(displayMonth)) 1 else -1
            userNavigated = true
            monthPickerOpen = false
            displayMonth = target
        }
    }

    // 跨月切日：跳过空日、到边界不循环、保持展开状态，同步月历高亮与月份标题
    val stepActiveDate: (Int) -> Unit = { delta ->
        val current = stripDate
        if (current != null && allActiveDates.isNotEmpty()) {
            val idx = allActiveDates.indexOf(current)
            val target = if (idx >= 0) allActiveDates.getOrNull(idx + delta) else null
            if (target != null) {
                stripDir = if (delta > 0) 1 else -1
                stripDate = target
                val targetMonth = YearMonth.from(target)
                if (targetMonth != displayMonth) {
                    slideAxis = MonthSlideAxis.HORIZONTAL
                    slideDir = if (targetMonth.isAfter(displayMonth)) 1 else -1
                    userNavigated = true
                    monthPickerOpen = false
                    displayMonth = targetMonth
                }
            }
        }
    }

    val focusSpecificDate: (LocalDate) -> Unit = { target ->
        val current = stripDate
        if (current != target) {
            stripDir = if (current != null && target.isBefore(current)) -1 else 1
            stripDate = target
        }
    }

    val triggerOpenDate: (LocalDate) -> Unit = { date ->
        if (openingDate == null) {
            openingDate = date
            scope.launch {
                try {
                    if (latestReduceMotion) {
                        onDate(date)
                    } else {
                        openLift.snapTo(0f)
                        openLift.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                        onDate(date)
                    }
                } finally {
                    openLift.snapTo(0f)
                    openingDate = null
                }
            }
        }
    }

    val latestActiveMonth = activeMonths.firstOrNull()
    val activeStripDate = stripDate
    val activeStripShots = if (activeStripDate != null) shotsByDate[activeStripDate].orEmpty() else emptyList()
    val hasStripContent = activeStripDate != null && activeStripShots.isNotEmpty()
    val effectiveExpanded = stripExpanded && hasStripContent

    val activeIdx = remember(allActiveDates, activeStripDate) {
        if (activeStripDate == null) -1 else allActiveDates.indexOf(activeStripDate)
    }
    val hasPrevActiveDate = activeIdx > 0
    val hasNextActiveDate = activeIdx in 0 until (allActiveDates.lastIndex)
    val prevStripDate = if (hasPrevActiveDate) allActiveDates[activeIdx - 1] else null
    val prevStripShots = if (prevStripDate != null) shotsByDate[prevStripDate].orEmpty() else emptyList()
    val nextStripDate = if (hasNextActiveDate) allActiveDates[activeIdx + 1] else null
    val nextStripShots = if (nextStripDate != null) shotsByDate[nextStripDate].orEmpty() else emptyList()

    LaunchedEffect(hasStripContent) {
        if (!hasStripContent && sheetProgress.value > 0f) {
            cancelSheetAnimation()
            sheetProgress.snapTo(0f)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(RollPalette.Paper)
    ) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        SideEffect { landscapeLayout = isLandscape }
        val narrow = maxWidth < 380.dp
        val shortScreen = maxHeight < 680.dp
        val horizontalPad = if (narrow || isLandscape) 12.dp else 16.dp
        val cellGap = if (narrow || isLandscape) 3.dp else 5.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (isLandscape) 4.dp else if (shortScreen) 6.dp else 10.dp)
        ) {
            CalendarTopBar(
                month = displayMonth,
                shotCount = monthShotCount,
                axis = slideAxis,
                dir = slideDir,
                canOpenPicker = activeMonths.size > 1,
                pickerOpen = monthPickerOpen,
                onTogglePicker = { monthPickerOpen = !monthPickerOpen },
                onBack = onBack,
                onPreviousMonth = { navigateToMonth(displayMonth.minusMonths(1), MonthSlideAxis.HORIZONTAL) },
                onNextMonth = { navigateToMonth(displayMonth.plusMonths(1), MonthSlideAxis.HORIZONTAL) },
                modifier = Modifier.padding(horizontal = horizontalPad)
            )

            AnimatedVisibility(
                visible = monthPickerOpen && activeMonths.size > 1,
                enter = panelEnter,
                exit = panelExit
            ) {
                MonthQuickPicker(
                    months = activeMonths,
                    shotsByDate = shotsByDate,
                    current = displayMonth,
                    onSelect = { navigateToMonth(it, MonthSlideAxis.HORIZONTAL) },
                    contentPadding = PaddingValues(horizontal = horizontalPad),
                    modifier = Modifier.padding(top = if (isLandscape) 4.dp else 8.dp)
                )
            }

            if (isLandscape) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad)
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.16f)
                            .fillMaxHeight()
                    ) {
                        WeekdayHeader(cellGap = cellGap)
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .background(RollPalette.Border)
                        )
                        CalendarGridStage(
                            month = displayMonth,
                            axis = slideAxis,
                            dir = slideDir,
                            userNavigated = userNavigated,
                            today = today,
                            stripDate = activeStripDate,
                            openingDate = openingDate,
                            openLift = openLift.asState(),
                            compressed = true,
                            collapsedHeight = null,
                            expandProgress = { 0f },
                            shotsByDate = shotsByDate,
                            covers = covers,
                            session = state.session,
                            cache = cache,
                            actions = actions,
                            horizontalPad = 0.dp,
                            cellGap = cellGap,
                            narrow = true,
                            onSwipeStep = { delta, swipeAxis ->
                                navigateToMonth(displayMonth.plusMonths(delta.toLong()), swipeAxis)
                            },
                            onOpenDate = triggerOpenDate,
                            onFocusDay = focusSpecificDate,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }

                    BottomFilmstripPanel(
                        stripDate = activeStripDate,
                        stripShots = activeStripShots,
                        prevDate = prevStripDate,
                        prevShots = prevStripShots,
                        nextDate = nextStripDate,
                        nextShots = nextStripShots,
                        stripDir = stripDir,
                        expanded = true,
                        sheetProgress = sheetProgress,
                        firstRowHeight = 0.dp,
                        collapsedHeight = 0.dp,
                        expandedHeight = 0.dp,
                        layout = layout,
                        hasPrevDate = hasPrevActiveDate,
                        hasNextDate = hasNextActiveDate,
                        latestActiveMonth = latestActiveMonth,
                        currentMonth = displayMonth,
                        listing = state.listing,
                        session = state.session,
                        cache = cache,
                        actions = actions,
                        narrow = true,
                        onCancelSheetAnim = {},
                        onSettleExpanded = { _, _ -> },
                        onStepDate = stepActiveDate,
                        onSelectDay = onSelectDay,
                        onOpenDay = onDate,
                        onJumpLatestMonth = { target -> navigateToMonth(target, MonthSlideAxis.HORIZONTAL) },
                        modifier = Modifier
                            .weight(0.84f)
                            .fillMaxHeight(),
                        landscapePane = true
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(if (shortScreen) 6.dp else 10.dp))

                WeekdayHeader(
                    cellGap = cellGap,
                    modifier = Modifier.padding(horizontal = horizontalPad)
                )

                Spacer(modifier = Modifier.height(5.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad)
                        .height(0.75.dp)
                        .background(RollPalette.Border)
                )

                // 主内容区（月历 + 底部弹性胶片面板）：
                // 固定两者测量尺寸，拖拽与吸附仅走 placement/draw 阶段，消除逐帧重组月历与缩略图跳大小
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                ) {
                    val bodyHeight = maxHeight
                    val bottomPad = if (shortScreen) 8.dp else 12.dp
                    val topGap = 6.dp
                    val panelInnerW = (maxWidth - horizontalPad * 2 - 24.dp).coerceAtLeast(120.dp)
                    val firstRowH = if (hasStripContent) {
                        computeFilmstripFirstRowHeight(panelInnerW, layout, narrow, activeStripShots)
                    } else {
                        0.dp
                    }
                    // 精确按实际组件高度核算：把手(16dp) + 标题含最小触控高度(48dp) + 间距(2dp) + 网格顶距(2dp) + 首行高 + 底距(10dp)
                    val collapsedSheetH = if (hasStripContent) {
                        (16.dp + 48.dp + 2.dp + 2.dp + firstRowH + 10.dp)
                            .coerceAtMost((bodyHeight * 0.42f).coerceAtLeast(148.dp))
                    } else {
                        54.dp
                    }
                    val expandedSheetH = (bodyHeight * 0.56f)
                        .coerceIn(
                            (collapsedSheetH + 104.dp).coerceAtMost((bodyHeight - 102.dp).coerceAtLeast(collapsedSheetH + 40.dp)),
                            (bodyHeight - 102.dp).coerceAtLeast(216.dp)
                        )
                    val calendarFullH = (bodyHeight - collapsedSheetH - topGap - bottomPad).coerceAtLeast(140.dp)
                    val calendarCollapsedH = (bodyHeight - expandedSheetH - topGap - bottomPad).coerceAtLeast(74.dp)
                    val densityPx = LocalDensity.current
                    val dragRangePx = with(densityPx) { (expandedSheetH - collapsedSheetH).coerceAtLeast(1.dp).toPx() }

                    CalendarGridStage(
                        month = displayMonth,
                        axis = slideAxis,
                        dir = slideDir,
                        userNavigated = userNavigated,
                        today = today,
                        stripDate = activeStripDate,
                        openingDate = openingDate,
                        openLift = openLift.asState(),
                        compressed = false,
                        collapsedHeight = if (hasStripContent) calendarCollapsedH else calendarFullH,
                        expandProgress = { if (hasStripContent) sheetProgress.value else 0f },
                        shotsByDate = shotsByDate,
                        covers = covers,
                        session = state.session,
                        cache = cache,
                        actions = actions,
                        horizontalPad = horizontalPad,
                        cellGap = cellGap,
                        narrow = narrow,
                        onSwipeStep = { delta, swipeAxis ->
                            navigateToMonth(displayMonth.plusMonths(delta.toLong()), swipeAxis)
                        },
                        onOpenDate = triggerOpenDate,
                        onFocusDay = focusSpecificDate,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(calendarFullH)
                    )

                    BottomFilmstripPanel(
                        stripDate = activeStripDate,
                        stripShots = activeStripShots,
                        prevDate = prevStripDate,
                        prevShots = prevStripShots,
                        nextDate = nextStripDate,
                        nextShots = nextStripShots,
                        stripDir = stripDir,
                        expanded = effectiveExpanded,
                        sheetProgress = sheetProgress,
                        firstRowHeight = firstRowH,
                        collapsedHeight = collapsedSheetH,
                        expandedHeight = if (hasStripContent) expandedSheetH else collapsedSheetH,
                        layout = layout,
                        hasPrevDate = hasPrevActiveDate,
                        hasNextDate = hasNextActiveDate,
                        latestActiveMonth = latestActiveMonth,
                        currentMonth = displayMonth,
                        listing = state.listing,
                        session = state.session,
                        cache = cache,
                        actions = actions,
                        narrow = narrow,
                        onCancelSheetAnim = { cancelSheetAnimation() },
                        onSettleExpanded = { target, vel ->
                            if (hasStripContent) animateSheetTo(target, vel)
                        },
                        onStepDate = stepActiveDate,
                        onSelectDay = onSelectDay,
                        onOpenDay = onDate,
                        onJumpLatestMonth = { target -> navigateToMonth(target, MonthSlideAxis.HORIZONTAL) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPad)
                            .padding(bottom = bottomPad)
                            .height(if (hasStripContent) expandedSheetH else collapsedSheetH)
                            .offset {
                                if (!hasStripContent) IntOffset.Zero
                                else IntOffset(0, ((1f - sheetProgress.value) * dragRangePx).roundToInt())
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarGridStage(
    month: YearMonth,
    axis: MonthSlideAxis,
    dir: Int,
    userNavigated: Boolean,
    today: LocalDate,
    stripDate: LocalDate?,
    openingDate: LocalDate?,
    openLift: State<Float>,
    compressed: Boolean,
    collapsedHeight: Dp?,
    expandProgress: () -> Float,
    shotsByDate: Map<LocalDate, List<Shot>>,
    covers: Map<LocalDate, List<Shot>>,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    horizontalPad: Dp,
    cellGap: Dp,
    narrow: Boolean,
    onSwipeStep: (delta: Int, axis: MonthSlideAxis) -> Unit,
    onOpenDate: (LocalDate) -> Unit,
    onFocusDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnSwipe by rememberUpdatedState(onSwipeStep)
    val reduceMotion = LocalReduceMotion.current
    val dragX = remember { mutableFloatStateOf(0f) }
    val dragY = remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = modifier) {
        val gridContentWidth = (maxWidth - horizontalPad * 2).coerceAtLeast(200.dp)
        val cellWidth = (gridContentWidth - cellGap * 6) / 7f
        val availableHeight = (maxHeight - 8.dp).coerceAtLeast(60.dp)
        val currentWeekCount = remember(month) { buildMonthCells(month).size / 7 }
        val minRowHeight = when {
            compressed -> 36.dp
            narrow -> 64.dp
            else -> 68.dp
        }
        val rowSpacing = when {
            compressed -> 1.5.dp
            currentWeekCount >= 6 -> 3.dp
            else -> 5.dp
        }
        val needsVerticalScroll = availableHeight < minRowHeight * currentWeekCount + rowSpacing * (currentWeekCount - 1)
        val allowVerticalSwipe = !needsVerticalScroll

        // 保留主日历上半区全部左右滑与上下滑翻月手势
        val swipeModifier = Modifier.pointerInput(allowVerticalSwipe) {
            val slop = viewConfiguration.touchSlop * 1.35f
            val threshold = 42.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pointerId = down.id
                val startPos = down.position
                var lockedAxis: MonthSlideAxis? = null
                var totalDx = 0f
                var totalDy = 0f

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) break
                    if (change.isConsumed && lockedAxis == null) break

                    totalDx = change.position.x - startPos.x
                    totalDy = change.position.y - startPos.y

                    if (lockedAxis == null) {
                        val absX = abs(totalDx)
                        val absY = abs(totalDy)
                        if (absX > slop && absX > absY * 1.15f) {
                            lockedAxis = MonthSlideAxis.HORIZONTAL
                        } else if (allowVerticalSwipe && absY > slop && absY > absX * 1.15f) {
                            lockedAxis = MonthSlideAxis.VERTICAL
                        }
                    }

                    when (lockedAxis) {
                        MonthSlideAxis.HORIZONTAL -> {
                            change.consume()
                            dragX.floatValue = (totalDx * 0.22f).coerceIn(-36f, 36f)
                            dragY.floatValue = 0f
                        }
                        MonthSlideAxis.VERTICAL -> {
                            change.consume()
                            dragY.floatValue = (totalDy * 0.20f).coerceIn(-32f, 32f)
                            dragX.floatValue = 0f
                        }
                        null -> Unit
                    }
                }

                dragX.floatValue = 0f
                dragY.floatValue = 0f

                when (lockedAxis) {
                    MonthSlideAxis.HORIZONTAL -> {
                        if (abs(totalDx) >= threshold) {
                            latestOnSwipe(if (totalDx < 0f) 1 else -1, MonthSlideAxis.HORIZONTAL)
                        }
                    }
                    MonthSlideAxis.VERTICAL -> {
                        if (abs(totalDy) >= threshold) {
                            latestOnSwipe(if (totalDy < 0f) 1 else -1, MonthSlideAxis.VERTICAL)
                        }
                    }
                    null -> Unit
                }
            }
        }

        val gridContainerModifier = Modifier
            .fillMaxSize()
            .then(swipeModifier)
            .graphicsLayer {
                translationX = dragX.floatValue
                translationY = dragY.floatValue
            }
            .then(if (needsVerticalScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = horizontalPad, vertical = 4.dp)

        Box(modifier = gridContainerModifier) {
            AnimatedContent(
                targetState = month,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(tween(0)).togetherWith(fadeOut(tween(0))) using null
                    } else {
                        val sign = if (dir != 0) {
                            dir.coerceIn(-1, 1)
                        } else if (targetState > initialState) {
                            1
                        } else {
                            -1
                        }
                        val transform = when (axis) {
                            MonthSlideAxis.HORIZONTAL -> {
                                (slideInHorizontally(tween(210, easing = FastOutSlowInEasing)) { sign * it } +
                                    fadeIn(tween(180, easing = FastOutSlowInEasing), initialAlpha = 0.88f))
                                    .togetherWith(
                                        slideOutHorizontally(tween(210, easing = FastOutSlowInEasing)) { -sign * it } +
                                            fadeOut(tween(210, easing = FastOutSlowInEasing), targetAlpha = 0.82f)
                                    )
                            }
                            MonthSlideAxis.VERTICAL -> {
                                (slideInVertically(tween(210, easing = FastOutSlowInEasing)) { sign * it } +
                                    fadeIn(tween(180, easing = FastOutSlowInEasing), initialAlpha = 0.88f))
                                    .togetherWith(
                                        slideOutVertically(tween(210, easing = FastOutSlowInEasing)) { -sign * it } +
                                            fadeOut(tween(210, easing = FastOutSlowInEasing), targetAlpha = 0.82f)
                                    )
                            }
                        }
                        transform using SizeTransform(clip = true) { _, _ ->
                            tween(210, easing = FastOutSlowInEasing)
                        }
                    }
                },
                label = "calendar month grid"
            ) { targetMonth ->
                val settle = remember(targetMonth) { Animatable(if (userNavigated && !reduceMotion) 0.42f else 1f) }
                LaunchedEffect(targetMonth, reduceMotion) {
                    if (settle.value < 1f) {
                        if (reduceMotion) settle.snapTo(1f)
                        else settle.animateTo(1f, tween(235, easing = FastOutSlowInEasing))
                    }
                }

                val cells = remember(targetMonth) { buildMonthCells(targetMonth) }
                val rows = remember(cells) { cells.chunked(7) }
                val rowGap = when {
                    compressed -> 1.5.dp
                    rows.size >= 6 -> 3.dp
                    else -> 5.dp
                }
                val computedRowHeight = if (needsVerticalScroll) {
                    minRowHeight
                } else {
                    val maxH = if (compressed) 58.dp else 94.dp
                    ((availableHeight - rowGap * (rows.size - 1)) / rows.size).coerceIn(minRowHeight, maxH)
                }
                val badgeHeight = if (compressed) 18.dp else 20.dp
                val fanUnit = minOf(cellWidth, (computedRowHeight - badgeHeight - 4.dp).coerceAtLeast(18.dp))

                // 计算底部面板拉起至半屏时上方月历的目标行距与等比封面缩放（超短屏平滑折叠到当前选中周）
                val densityObj = LocalDensity.current
                val fullRowPx = with(densityObj) { computedRowHeight.roundToPx() }
                val fullGapPx = with(densityObj) { rowGap.roundToPx() }
                val targetAvailH = if (collapsedHeight != null) {
                    (collapsedHeight - 8.dp).coerceAtLeast(52.dp)
                } else {
                    availableHeight
                }
                val targetAvailPx = with(densityObj) { targetAvailH.roundToPx() }
                val foldToSelectedWeek = collapsedHeight != null && targetAvailH < 36.dp * rows.size
                val focusRowIndex = remember(rows, stripDate, today) {
                    val focus = stripDate ?: today
                    val idx = rows.indexOfFirst { week -> week.any { it == focus } }
                    if (idx >= 0) idx else 0
                }
                val compGapPx = with(densityObj) { 1.5.dp.roundToPx() }
                val compRowPx = if (foldToSelectedWeek) {
                    minOf(fullRowPx, targetAvailPx).coerceAtLeast(1)
                } else {
                    ((targetAvailPx - compGapPx * (rows.size - 1)) / rows.size.coerceAtLeast(1))
                        .coerceIn(with(densityObj) { 34.dp.roundToPx() }, fullRowPx.coerceAtLeast(1))
                }
                val fanTargetScale = if (collapsedHeight == null || fullRowPx <= 0) {
                    1f
                } else {
                    val badgePx = with(densityObj) { 21.dp.toPx() }
                    val fullFanH = (fullRowPx - badgePx).coerceAtLeast(12f)
                    val compFanH = (compRowPx - badgePx).coerceAtLeast(10f)
                    (compFanH / fullFanH).coerceIn(0.46f, 1f)
                }

                val shotsForMonth = remember(shotsByDate, targetMonth) {
                    val map = HashMap<Int, List<Shot>>()
                    for ((date, list) in shotsByDate) {
                        if (date.year == targetMonth.year && date.month == targetMonth.month) {
                            map[date.dayOfMonth] = list
                        }
                    }
                    map
                }

                val monthSettleState = settle.asState()
                val sharedFanScale: (() -> Float)? = if (fanTargetScale < 0.999f) {
                    remember(fanTargetScale, expandProgress) {
                        {
                            val p = expandProgress().coerceIn(0f, 1f)
                            1f + (fanTargetScale - 1f) * p
                        }
                    }
                } else {
                    null
                }

                // 固定测量高度为 fullRowPx，拖动期间仅在 placement 阶段实时插值每行 y 坐标，0 次重组 0 次重测
                Layout(
                    content = {
                        rows.forEachIndexed { rowIdx, week ->
                            val rowFanScale = if (foldToSelectedWeek && rowIdx != focusRowIndex) {
                                null
                            } else {
                                sharedFanScale
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(cellGap)
                            ) {
                                week.forEach { date ->
                                    if (date == null) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    } else {
                                        val dayShots = shotsForMonth[date.dayOfMonth].orEmpty()
                                        val dayCovers = remember(date, covers[date], dayShots) {
                                            resolveDayCovers(date, covers, dayShots)
                                        }
                                        CalendarDayCell(
                                            date = date,
                                            isToday = date == today,
                                            isStripSelected = date == stripDate,
                                            shotCount = dayShots.size,
                                            dayCovers = dayCovers,
                                            cellWidth = fanUnit,
                                            compactBadge = compressed,
                                            fanScale = rowFanScale,
                                            session = session,
                                            cache = cache,
                                            actions = actions,
                                            monthSettle = monthSettleState,
                                            liftState = if (openingDate == date) openLift else null,
                                            onClick = { onOpenDate(date) },
                                            onLongClick = { onFocusDay(date) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        )
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { measurables, constraints ->
                    val rowConstraints = Constraints.fixed(constraints.maxWidth, fullRowPx)
                    val placeables = measurables.map { it.measure(rowConstraints) }
                    val fullTotalH = placeables.size * fullRowPx + (placeables.size - 1).coerceAtLeast(0) * fullGapPx
                    layout(constraints.maxWidth, fullTotalH) {
                        val p = expandProgress().coerceIn(0f, 1f)
                        val rowFade = if (foldToSelectedWeek) (1f - p * 1.45f).coerceIn(0f, 1f) else 1f
                        val step0 = (fullRowPx + fullGapPx).toFloat()
                        val step1 = (compRowPx + compGapPx).toFloat()
                        val focusTargetTop = ((targetAvailPx - fullRowPx) / 2f).coerceAtLeast(0f)
                        placeables.forEachIndexed { idx, placeable ->
                            val isFoldingAway = foldToSelectedWeek && idx != focusRowIndex
                            if (isFoldingAway && rowFade <= 0.001f) return@forEachIndexed
                            val y0 = idx * step0
                            val y1 = if (foldToSelectedWeek) {
                                focusTargetTop + (idx - focusRowIndex) * (compRowPx * 0.22f)
                            } else {
                                idx * step1
                            }
                            val y = (y0 + (y1 - y0) * p).roundToInt()
                            val z = if (foldToSelectedWeek && idx == focusRowIndex) 1f else 0f
                            if (isFoldingAway && rowFade < 0.999f) {
                                placeable.placeRelativeWithLayer(x = 0, y = y, zIndex = z) {
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                    alpha = rowFade
                                }
                            } else {
                                placeable.placeRelative(x = 0, y = y, zIndex = z)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarTopBar(
    month: YearMonth,
    shotCount: Int,
    axis: MonthSlideAxis,
    dir: Int,
    canOpenPicker: Boolean,
    pickerOpen: Boolean,
    onTogglePicker: () -> Unit,
    onBack: () -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val chevronAngle = animateFloatAsState(
        targetValue = if (pickerOpen) 180f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 190, easing = FastOutSlowInEasing),
        label = "picker chevron"
    )
    val titleTouch = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RollCircleIconButton(
            onClick = onBack,
            size = 38.dp,
            modifier = Modifier.semantics { contentDescription = "返回相册" }
        ) {
            RollIcons.ChevronLeft(color = RollPalette.Ink, size = 18.dp)
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .then(
                    if (canOpenPicker) {
                        Modifier
                            .pressFeedback(titleTouch)
                            .clickable(
                                interactionSource = titleTouch,
                                indication = null,
                                role = Role.Button,
                                onClick = onTogglePicker
                            )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                AnimatedContent(
                    targetState = month.year,
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(tween(0)).togetherWith(fadeOut(tween(0))) using null
                        } else {
                            val sign = if (targetState > initialState) 1 else -1
                            (slideInVertically(tween(200, easing = FastOutSlowInEasing)) { sign * it } +
                                fadeIn(tween(180, easing = FastOutSlowInEasing), initialAlpha = 0.25f))
                                .togetherWith(
                                    slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -sign * it } +
                                        fadeOut(tween(160, easing = FastOutSlowInEasing))
                                ) using SizeTransform(clip = true) { _, _ ->
                                tween(200, easing = FastOutSlowInEasing)
                            }
                        }
                    },
                    label = "year roller"
                ) { year ->
                    Text(
                        text = year.toString(),
                        color = RollPalette.InkMuted,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedContent(
                        targetState = month,
                        contentAlignment = Alignment.CenterStart,
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(tween(0)).togetherWith(fadeOut(tween(0))) using null
                            } else {
                                val sign = if (dir != 0) {
                                    dir.coerceIn(-1, 1)
                                } else if (targetState > initialState) {
                                    1
                                } else {
                                    -1
                                }
                                val travelFactor = if (axis == MonthSlideAxis.VERTICAL) 1f else 0.9f
                                (slideInVertically(tween(200, easing = FastOutSlowInEasing)) { (sign * it * travelFactor).toInt() } +
                                    fadeIn(tween(180, easing = FastOutSlowInEasing), initialAlpha = 0.25f))
                                    .togetherWith(
                                        slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { (-sign * it * travelFactor).toInt() } +
                                            fadeOut(tween(160, easing = FastOutSlowInEasing))
                                    ) using SizeTransform(clip = true) { initialSize, targetSize ->
                                    if (targetSize.width > initialSize.width) {
                                        tween(80, easing = FastOutSlowInEasing)
                                    } else {
                                        tween(200, easing = FastOutSlowInEasing)
                                    }
                                }
                            }
                        },
                        label = "month roller"
                    ) { target ->
                        Text(
                            text = "${target.monthValue}月",
                            color = RollPalette.Ink,
                            fontSize = 23.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    if (canOpenPicker) {
                        val chevronPath = remember { Path() }
                        Canvas(
                            modifier = Modifier
                                .padding(bottom = 6.dp)
                                .size(11.dp)
                                .graphicsLayer { rotationZ = chevronAngle.value }
                        ) {
                            val sw = 1.6.dp.toPx()
                            chevronPath.reset()
                            chevronPath.moveTo(size.width * 0.16f, size.height * 0.34f)
                            chevronPath.lineTo(size.width * 0.50f, size.height * 0.68f)
                            chevronPath.lineTo(size.width * 0.84f, size.height * 0.34f)
                            drawPath(
                                path = chevronPath,
                                color = RollPalette.InkSecondary,
                                style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }

                    if (shotCount > 0) {
                        Text(
                            text = "$shotCount 张",
                            color = RollPalette.InkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RollCircleIconButton(
                onClick = onPreviousMonth,
                size = 34.dp,
                modifier = Modifier.semantics { contentDescription = "上个月" }
            ) {
                RollIcons.ChevronLeft(color = RollPalette.Ink, size = 15.dp)
            }
            RollCircleIconButton(
                onClick = onNextMonth,
                size = 34.dp,
                modifier = Modifier.semantics { contentDescription = "下个月" }
            ) {
                RollIcons.ChevronRight(color = RollPalette.Ink, size = 15.dp)
            }
        }
    }
}

@Composable
private fun MonthQuickPicker(
    months: List<YearMonth>,
    shotsByDate: Map<LocalDate, List<Shot>>,
    current: YearMonth,
    onSelect: (YearMonth) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val multiYear = remember(months) { months.map { it.year }.distinct().size > 1 }
    val monthCounts = remember(shotsByDate) {
        val counts = HashMap<YearMonth, Int>()
        for ((date, list) in shotsByDate) {
            val ym = YearMonth.from(date)
            counts[ym] = (counts[ym] ?: 0) + list.size
        }
        counts
    }

    LaunchedEffect(current, months) {
        val idx = months.indexOf(current)
        if (idx >= 0) listState.animateScrollToItem(idx)
    }

    LazyRow(
        state = listState,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(months, key = { "${it.year}_${it.monthValue}" }) { item ->
            val selected = item == current
            val touch = remember { MutableInteractionSource() }
            val fill by animateColorAsState(
                if (selected) RollPalette.Ink else RollPalette.Surface,
                tween(155),
                label = "picker fill"
            )
            val mainTint by animateColorAsState(
                if (selected) RollPalette.OnDark else RollPalette.Ink,
                tween(155),
                label = "picker tint"
            )
            val subTint = if (selected) RollPalette.OnDark.copy(alpha = 0.72f) else RollPalette.InkMuted
            val count = monthCounts[item] ?: 0

            Surface(
                onClick = { onSelect(item) },
                interactionSource = touch,
                shape = RoundedCornerShape(14.dp),
                color = fill,
                border = if (selected) null else BorderStroke(0.75.dp, RollPalette.Border),
                modifier = Modifier.pressFeedback(touch)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    if (multiYear) {
                        Text(
                            text = item.year.toString(),
                            color = subTint,
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${item.monthValue}月",
                            color = mainTint,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = count.toString(),
                            color = if (selected) RollPalette.AccentSoft else RollPalette.Accent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekdayHeader(
    cellGap: Dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(cellGap)
    ) {
        WeekdayLabels.forEachIndexed { index, day ->
            val weekend = index >= 5
            Text(
                text = day,
                color = if (weekend) RollPalette.InkMuted else RollPalette.InkSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isToday: Boolean,
    isStripSelected: Boolean,
    shotCount: Int,
    dayCovers: List<Shot>,
    cellWidth: Dp,
    compactBadge: Boolean,
    fanScale: (() -> Float)?,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    monthSettle: State<Float>,
    liftState: State<Float>?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasPhotos = shotCount > 0 && dayCovers.isNotEmpty()
    val description = remember(date, shotCount, isToday) {
        val base = "${date.year}年${date.monthValue}月${date.dayOfMonth}日，${shotCount}张照片"
        if (isToday) "今天，$base" else base
    }
    val touch = if (hasPhotos) remember { MutableInteractionSource() } else null

    val cellModifier = modifier
        .semantics(mergeDescendants = true) { contentDescription = description }
        .then(
            if (hasPhotos && touch != null) {
                Modifier
                    .clipToBounds()
                    .pressFeedback(touch)
                    .combinedClickable(
                        interactionSource = touch,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
            } else {
                Modifier
            }
        )
        .padding(vertical = if (compactBadge) 1.dp else 2.dp)

    Column(
        modifier = cellModifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DayNumberBadge(
            day = date.dayOfMonth,
            isToday = isToday,
            isStripSelected = isStripSelected && hasPhotos,
            hasPhotos = hasPhotos,
            compact = compactBadge
        )

        if (hasPhotos) {
            Spacer(modifier = Modifier.height(if (compactBadge) 1.dp else 2.dp))

            val fanBoxModifier = if (fanScale != null) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .graphicsLayer {
                        val s = fanScale().coerceIn(0.42f, 1f)
                        if (s < 0.999f) {
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleX = s
                            scaleY = s
                        }
                    }
            } else {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            }

            Box(
                modifier = fanBoxModifier,
                contentAlignment = Alignment.Center
            ) {
                DayPhotoFan(
                    covers = dayCovers,
                    cellWidth = cellWidth,
                    session = session,
                    cache = cache,
                    actions = actions,
                    monthSettle = monthSettle,
                    liftState = liftState
                )
            }
        }
    }
}

@Composable
private fun DayNumberBadge(
    day: Int,
    isToday: Boolean,
    isStripSelected: Boolean,
    hasPhotos: Boolean,
    compact: Boolean
) {
    val badgeBg = when {
        isToday && hasPhotos -> RollPalette.Accent
        isToday -> RollPalette.AccentSoft
        isStripSelected -> RollPalette.Ink
        else -> Color.Transparent
    }
    val textColor = when {
        isToday && hasPhotos -> RollPalette.OnDark
        isToday -> RollPalette.Accent
        isStripSelected -> RollPalette.OnDark
        hasPhotos -> RollPalette.Ink
        else -> RollPalette.InkMuted.copy(alpha = 0.58f)
    }

    Box(
        modifier = Modifier
            .size(if (compact) 18.dp else 20.dp)
            .clip(CircleShape)
            .background(badgeBg)
            .then(
                if (isToday && isStripSelected) {
                    Modifier.border(1.2.dp, RollPalette.Ink, CircleShape)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = day.toString(),
            color = textColor,
            fontSize = if (compact) 10.5.sp else 11.5.sp,
            fontWeight = when {
                isToday || isStripSelected -> FontWeight.Bold
                hasPhotos -> FontWeight.SemiBold
                else -> FontWeight.Normal
            },
            maxLines = 1
        )
    }
}

@Composable
private fun DayPhotoFan(
    covers: List<Shot>,
    cellWidth: Dp,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    monthSettle: State<Float>,
    liftState: State<Float>?
) {
    val poses = when (covers.size) {
        1 -> SingleFanPoses
        2 -> TwoFanPoses
        else -> ThreeFanPoses
    }

    val ordered = remember(covers) {
        when (covers.size) {
            1 -> listOf(covers[0] to true)
            2 -> listOf(covers[1] to false, covers[0] to true)
            else -> listOf(covers[1] to false, covers[2] to false, covers[0] to true)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        ordered.forEachIndexed { index, (shot, isPrimary) ->
            val pose = poses.getOrElse(index) { poses.last() }
            val cardW = cellWidth * pose.widthFraction
            val cardH = cardW * (if (covers.size == 1) 1.03f else 1.12f)

            Box(
                modifier = Modifier
                    .width(cardW)
                    .height(cardH)
                    .graphicsLayer {
                        val s = monthSettle.value
                        val lift = liftState?.value ?: 0f
                        val cw = cellWidth.toPx()
                        rotationZ = pose.rotation * s + pose.liftRotation * lift
                        translationX = cw * (pose.offsetXFraction * s + pose.liftXFraction * lift)
                        translationY = cw * (pose.offsetYFraction * s + pose.liftYFraction * lift)
                        if (lift != 0f) {
                            val boost = if (isPrimary) 1f + 0.08f * lift else 1f + 0.03f * lift
                            scaleX = boost
                            scaleY = boost
                        }
                        shape = StackCardShape
                        clip = true
                    }
                    .drawWithContent {
                        drawContent()
                        val strokePx = 0.55.dp.toPx()
                        val half = strokePx * 0.5f
                        val radius = (5.5.dp.toPx() - half).coerceAtLeast(0f)
                        drawRoundRect(
                            color = StackBorderTint,
                            topLeft = Offset(half, half),
                            size = Size(
                                (size.width - strokePx).coerceAtLeast(0f),
                                (size.height - strokePx).coerceAtLeast(0f)
                            ),
                            cornerRadius = CornerRadius(radius, radius),
                            style = Stroke(width = strokePx)
                        )
                    }
            ) {
                Thumbnail(
                    shot = shot,
                    session = session,
                    cache = cache,
                    actions = actions,
                    modifier = Modifier.fillMaxSize(),
                    dense = true,
                    localOnly = !isPrimary
                )
            }
        }
    }
}

private fun filmstripMosaicRowHeight(baseTileH: Dp, heightFactor: Float): Dp {
    val maxRowH = (baseTileH * 1.28f).coerceAtLeast(44.dp)
    return (baseTileH * heightFactor).coerceIn(44.dp, maxRowH)
}

private fun computeFilmstripFirstRowHeight(
    panelInnerW: Dp,
    layout: AlbumLayout,
    narrow: Boolean,
    dayShots: List<Shot>
): Dp {
    return if (layout == AlbumLayout.MOSAIC) {
        val mCols = if (narrow) 3 else 4
        val baseH = ((panelInnerW - 5.dp * (mCols - 1)) / mCols).coerceAtLeast(44.dp)
        val firstFactor = buildMosaicCells(dayShots, mCols).firstOrNull()?.heightFactor
            ?: if (mCols == 3) 1.24f else 1.16f
        filmstripMosaicRowHeight(baseH, firstFactor)
    } else {
        val gCols = if (narrow) 4 else 5
        ((panelInnerW - 6.dp * (gCols - 1)) / gCols).coerceAtLeast(44.dp)
    }
}

@Composable
private fun BottomFilmstripPanel(
    stripDate: LocalDate?,
    stripShots: List<Shot>,
    prevDate: LocalDate?,
    prevShots: List<Shot>,
    nextDate: LocalDate?,
    nextShots: List<Shot>,
    stripDir: Int,
    expanded: Boolean,
    sheetProgress: Animatable<Float, AnimationVector1D>,
    firstRowHeight: Dp,
    collapsedHeight: Dp,
    expandedHeight: Dp,
    layout: AlbumLayout,
    hasPrevDate: Boolean,
    hasNextDate: Boolean,
    latestActiveMonth: YearMonth?,
    currentMonth: YearMonth,
    listing: Boolean,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    narrow: Boolean,
    onCancelSheetAnim: () -> Unit,
    onSettleExpanded: (Boolean, Float) -> Unit,
    onStepDate: (Int) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onJumpLatestMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    landscapePane: Boolean = false
) {
    val hasContent = stripDate != null && stripShots.isNotEmpty()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    // 当前主日期页对应的 LazyGridState 引用（非 State，零重组），供 nestedCollapse 与收起归顶读取
    val activeGridStateHolder = remember { arrayOfNulls<LazyGridState>(1) }

    val latestHasPrev by rememberUpdatedState(hasPrevDate)
    val latestHasNext by rememberUpdatedState(hasNextDate)
    val latestOnCancelSheetAnim by rememberUpdatedState(onCancelSheetAnim)
    val latestOnSettleExpanded by rememberUpdatedState(onSettleExpanded)
    val latestOnStepDate by rememberUpdatedState(onStepDate)

    // 单一可打断的连续双页滑动轨道（范围 [-pageStride, +pageStride]，仅在 graphicsLayer 读取）
    val swipeOffsetX = remember { Animatable(0f) }
    val swipeAnimJobRef = remember { arrayOfNulls<Job>(1) }
    val pendingCommitDeltaRef = remember { intArrayOf(0) }
    val latestStripDate by rememberUpdatedState(stripDate)
    var handoffFromDate by remember { mutableStateOf<LocalDate?>(null) }
    var handoffShiftPx by remember { mutableFloatStateOf(0f) }
    val handoffSnapZeroRef = remember { booleanArrayOf(false) }
    val horizontalDraggingRef = remember { booleanArrayOf(false) }
    val horizontalAnchorXRef = remember { floatArrayOf(0f) }
    val placedProgressRef = remember { floatArrayOf(sheetProgress.value) }
    val panelWidthPx = remember { mutableFloatStateOf(0f) }
    val pageGapPx = with(density) { 12.dp.toPx() }
    val dragRangePx = with(density) { (expandedHeight - collapsedHeight).coerceAtLeast(1.dp).toPx() }
    val headerDragZonePx = with(density) { 66.dp.toPx() }
    val cardClipPath = remember { Path() }
    val topRPx = with(density) { 22.dp.toPx() }
    val bottomRPx = with(density) { 18.dp.toPx() }
    val collapsedHeightPx = with(density) { collapsedHeight.toPx() }
    val expandedHeightPx = with(density) { expandedHeight.toPx() }
    val haloTopLeft = Offset(0f, with(density) { (-1.5).dp.toPx() })
    val haloExtraHeightPx = with(density) { 2.dp.toPx() }
    val glowInsetPx = topRPx
    val glowYPx = with(density) { 0.7.dp.toPx() }
    val glowStart = Offset(glowInsetPx, glowYPx)
    val glowStrokeWidthPx = with(density) { 1.dp.toPx() }
    val topCornerRadius = CornerRadius(topRPx, topRPx)
    val bottomCornerRadius = CornerRadius(bottomRPx, bottomRPx)
    val sheetBgBrush = remember(SheetTopTint, SheetBottomTint) {
        Brush.verticalGradient(0f to SheetTopTint, 1f to SheetBottomTint)
    }
    val sheetGlowBrush = remember(SheetGlowTint) {
        Brush.horizontalGradient(
            0f to Color.Transparent,
            0.18f to SheetGlowTint,
            0.82f to SheetGlowTint,
            1f to Color.Transparent
        )
    }
    val sheetRimStroke = remember(density) { Stroke(width = with(density) { 0.6.dp.toPx() }) }
    val clipBounds = remember(topRPx, bottomRPx) { FloatArray(2) { -1f } }

    fun pageStridePx(): Float =
        (panelWidthPx.floatValue.takeIf { it > 1f } ?: with(density) { 320.dp.toPx() }) + pageGapPx

    // 仅在真正横向拉出时按需组合那一侧相邻有片日，静止时只组合当前 1 页
    fun effectiveSwipeOffsetX(): Float {
        val from = handoffFromDate
        val shift = if (from != null && from != latestStripDate) handoffShiftPx else 0f
        return swipeOffsetX.value + shift
    }

    val visibleAdjacentDir by remember {
        derivedStateOf {
            val x = effectiveSwipeOffsetX()
            when {
                x < -0.5f -> 1
                x > 0.5f -> -1
                else -> 0
            }
        }
    }

    // 中途打断正在提交的翻页动画时，按需立即无跳变提交并折算剩余偏移
    fun dispatchDateStep(delta: Int, shiftPx: Float, snapZero: Boolean) {
        val from = latestStripDate
        if (from != null && handoffFromDate == from) return
        if (from != null) {
            handoffFromDate = from
            handoffShiftPx = shiftPx
            handoffSnapZeroRef[0] = snapZero
        }
        latestOnStepDate(delta)
        if (from == null) {
            swipeAnimJobRef[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) { swipeOffsetX.snapTo(0f) }
        }
    }

    fun commitPendingPageNow() {
        val d = pendingCommitDeltaRef[0]
        if (d != 0) {
            pendingCommitDeltaRef[0] = 0
            dispatchDateStep(d, d * pageStridePx(), snapZero = false)
        }
    }

    fun animatePageRebound(initialVelX: Float = 0f) {
        pendingCommitDeltaRef[0] = 0
        swipeAnimJobRef[0]?.cancel()
        if (latestReduceMotion) {
            swipeAnimJobRef[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                swipeOffsetX.snapTo(0f)
            }
            return
        }
        swipeAnimJobRef[0] = scope.launch {
            val dist = -swipeOffsetX.value
            val maxToward = 23.2f * abs(dist)
            val clampedVel = when {
                dist > 0f -> initialVelX.coerceIn(-2000f, maxToward.coerceAtMost(2800f))
                dist < 0f -> initialVelX.coerceIn((-maxToward).coerceAtLeast(-2800f), 2000f)
                else -> 0f
            }
            swipeOffsetX.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 1f,
                    stiffness = 540f,
                    visibilityThreshold = 1f
                ),
                initialVelocity = clampedVel
            )
        }
    }

    fun animatePageCommit(delta: Int, initialVelX: Float = 0f, fromButton: Boolean = false) {
        if (handoffFromDate != null && handoffFromDate == latestStripDate) return
        if (fromButton && pendingCommitDeltaRef[0] != 0) {
            val pending = pendingCommitDeltaRef[0]
            swipeAnimJobRef[0]?.cancel()
            if (pending == -delta) {
                animatePageRebound()
            } else {
                commitPendingPageNow()
            }
            return
        }
        if (delta > 0 && !latestHasNext) return
        if (delta < 0 && !latestHasPrev) return
        swipeAnimJobRef[0]?.cancel()
        if (latestReduceMotion) {
            pendingCommitDeltaRef[0] = 0
            dispatchDateStep(delta, -swipeOffsetX.value, snapZero = true)
            return
        }
        val stride = pageStridePx()
        val targetX = -delta * stride
        pendingCommitDeltaRef[0] = delta
        swipeAnimJobRef[0] = scope.launch {
            val dist = targetX - swipeOffsetX.value
            val maxToward = (if (fromButton) 20.9f else 22.3f) * abs(dist)
            val clampedVel = if (fromButton) {
                0f
            } else when {
                dist > 0f -> initialVelX.coerceIn(-2200f, maxToward.coerceAtMost(4200f))
                dist < 0f -> initialVelX.coerceIn((-maxToward).coerceAtLeast(-4200f), 2200f)
                else -> 0f
            }
            swipeOffsetX.animateTo(
                targetValue = targetX,
                animationSpec = spring(
                    dampingRatio = 1f,
                    stiffness = if (fromButton) 440f else 500f,
                    visibilityThreshold = 1.5f
                ),
                initialVelocity = clampedVel
            )
            if (pendingCommitDeltaRef[0] == delta) {
                pendingCommitDeltaRef[0] = 0
                dispatchDateStep(delta, -swipeOffsetX.value, snapZero = true)
            }
        }
    }

    // 外部切月/长按选日时清理残留横移，翻页交接时在新日期到达瞬间原子归位避免闪回
    LaunchedEffect(stripDate) {
        val from = handoffFromDate
        if (from != null && from != stripDate) {
            val shift = handoffShiftPx
            val snapZero = handoffSnapZeroRef[0]
            val stride = pageStridePx()
            val target = if (snapZero && !horizontalDraggingRef[0]) {
                0f
            } else {
                (swipeOffsetX.value + shift).coerceIn(-stride, stride)
            }
            if (horizontalDraggingRef[0]) horizontalAnchorXRef[0] += shift
            swipeOffsetX.snapTo(target)
            handoffFromDate = null
            handoffShiftPx = 0f
            handoffSnapZeroRef[0] = false
            if (!horizontalDraggingRef[0] && abs(target) > 0.5f) animatePageRebound()
        } else if (from == null && !horizontalDraggingRef[0]) {
            pendingCommitDeltaRef[0] = 0
            swipeAnimJobRef[0]?.cancel()
            if (abs(swipeOffsetX.value) > 0.5f) swipeOffsetX.snapTo(0f)
        }
    }
    val gridStatesByDay = remember(layout) { mutableMapOf<LocalDate, LazyGridState>() }
    val sheetCollapsed by remember { derivedStateOf { sheetProgress.value <= 0.01f } }
    LaunchedEffect(sheetCollapsed, landscapePane) {
        if (sheetCollapsed && !landscapePane) {
            val g = activeGridStateHolder[0]
            if (gridStatesByDay.size > 1) {
                val it = gridStatesByDay.entries.iterator()
                while (it.hasNext()) {
                    if (it.next().value !== g) it.remove()
                }
            }
            if (g != null && (g.firstVisibleItemIndex != 0 || g.firstVisibleItemScrollOffset != 0)) {
                g.scrollToItem(0)
            }
        }
    }

    // 展开态网格顶置下拉时直接 1:1 实时驱动 sheetProgress 跟手收起，途中向上推可即时反向拉回
    val nestedCollapse = remember(dragRangePx, landscapePane) {
        var draggingSheetFromGrid = false
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (landscapePane || source != NestedScrollSource.Drag) return Offset.Zero
                val curP = sheetProgress.value
                if (draggingSheetFromGrid || (curP < 0.999f && curP > 0f)) {
                    latestOnCancelSheetAnim()
                    val nextP = (curP - available.y / dragRangePx).coerceIn(0f, 1f)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { sheetProgress.snapTo(nextP) }
                    if (nextP >= 0.999f && available.y < 0f) {
                        draggingSheetFromGrid = false
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val g = activeGridStateHolder[0]
                if (
                    !landscapePane &&
                    g != null &&
                    source == NestedScrollSource.Drag &&
                    available.y > 0f &&
                    g.firstVisibleItemIndex == 0 &&
                    g.firstVisibleItemScrollOffset == 0
                ) {
                    val curP = sheetProgress.value
                    if (curP > 0f) {
                        draggingSheetFromGrid = true
                        latestOnCancelSheetAnim()
                        val nextP = (curP - available.y / dragRangePx).coerceIn(0f, 1f)
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { sheetProgress.snapTo(nextP) }
                        return Offset(0f, available.y)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (landscapePane) return Velocity.Zero
                val curP = sheetProgress.value
                if (draggingSheetFromGrid || (curP > 0.001f && curP < 0.999f)) {
                    draggingSheetFromGrid = false
                    val vy = available.y
                    val flingThreshold = with(density) { 280.dp.toPx() }
                    val target = when {
                        vy > flingThreshold -> false
                        vy < -flingThreshold -> true
                        else -> curP >= 0.56f
                    }
                    latestOnSettleExpanded(target, -vy / dragRangePx)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!landscapePane && draggingSheetFromGrid) {
                    draggingSheetFromGrid = false
                    latestOnSettleExpanded(sheetProgress.value >= 0.56f, 0f)
                }
                return Velocity.Zero
            }
        }
    }

    // 整块底部面板手势（含缩略图区）：
    // - 横向：1:1 双页连续跟手翻页（相邻有片日从侧边同步接进），边界橡皮筋，松手从实际位置走完或回弹
    // - 纵向：收起态任意位置 1:1 跟手上下拖拽展开/反向收回；展开态把手与标题区 1:1 跟手下拉收起（网格区交由 nestedCollapse）
    val panelGesture = Modifier.pointerInput(hasContent, dragRangePx, landscapePane) {
        if (!hasContent) return@pointerInput
        val slop = viewConfiguration.touchSlop * 1.1f
        val flingVxPx = 380.dp.toPx()
        val flingVyPx = 300.dp.toPx()
        val velocityTracker = VelocityTracker()

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pointerId = down.id
            val startLocalX = down.position.x
            val startLocalY = down.position.y
            val startProgress = sheetProgress.value
            val startScreenY = startLocalY + (1f - placedProgressRef[0]) * dragRangePx
            val startInHeader = startLocalY <= headerDragZonePx
            val canClaimVertical = !landscapePane && (startProgress < 0.95f || startInHeader)
            var lockedAxis: MonthSlideAxis? = null
            var horizontalAnchorLocalX = startLocalX
            var verticalAnchorP = startProgress
            var verticalAnchorScreenY = startScreenY
            var releasedCleanly = false
            velocityTracker.resetTracking()
            velocityTracker.addPosition(down.uptimeMillis, Offset(startLocalX, startScreenY))

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } > 1) break
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        if (lockedAxis != null) change.consume()
                        releasedCleanly = event.changes.none { it.pressed }
                        break
                    }

                    val curP = sheetProgress.value
                    val screenY = change.position.y + (1f - placedProgressRef[0]) * dragRangePx
                    val totalDx = change.position.x - startLocalX
                    val totalScreenDy = screenY - startScreenY
                    velocityTracker.addPosition(change.uptimeMillis, Offset(change.position.x, screenY))

                    if (lockedAxis == null) {
                        val absX = abs(totalDx)
                        val absY = abs(totalScreenDy)
                        if (absX > slop && absX > absY * 1.15f) {
                            lockedAxis = MonthSlideAxis.HORIZONTAL
                            horizontalDraggingRef[0] = true
                            swipeAnimJobRef[0]?.cancel()
                            val stride = pageStridePx()
                            val pending = pendingCommitDeltaRef[0]
                            val sameDir = (pending > 0 && totalDx < 0f) || (pending < 0 && totalDx > 0f)
                            if (pending != 0 && ((sameDir && abs(swipeOffsetX.value) >= stride * 0.45f) ||
                                    abs(swipeOffsetX.value) >= stride * 0.88f)
                            ) {
                                commitPendingPageNow()
                            } else {
                                pendingCommitDeltaRef[0] = 0
                            }
                            if (handoffFromDate != null && handoffFromDate == latestStripDate) {
                                handoffSnapZeroRef[0] = false
                            }
                            horizontalAnchorXRef[0] = swipeOffsetX.value
                            horizontalAnchorLocalX = change.position.x
                        } else if (absY > slop && absY > absX * 1.15f) {
                            val pullingDownAtBottom = curP <= 0.01f && totalScreenDy > 0f
                            val pushingUpAtTop = curP >= 0.99f && totalScreenDy < 0f
                            if (canClaimVertical && !pullingDownAtBottom && !pushingUpAtTop) {
                                lockedAxis = MonthSlideAxis.VERTICAL
                                latestOnCancelSheetAnim()
                                // 半途打断吸附动画时，以锁定瞬间的实际位置作为基准，避免 1 帧位置跳变
                                verticalAnchorP = sheetProgress.value
                                verticalAnchorScreenY = screenY
                            } else {
                                break
                            }
                        }
                    }

                    when (lockedAxis) {
                        MonthSlideAxis.HORIZONTAL -> {
                            change.consume()
                            val stride = pageStridePx()
                            val rawX = horizontalAnchorXRef[0] + (change.position.x - horizontalAnchorLocalX)
                            val awaitingHandoff = handoffFromDate != null && handoffFromDate == latestStripDate
                            val blockedEdge = !awaitingHandoff && ((rawX < 0f && !latestHasNext) || (rawX > 0f && !latestHasPrev))
                            val nextX = if (blockedEdge) {
                                val sign = if (rawX < 0f) -1f else 1f
                                val mag = abs(rawX)
                                sign * (mag / (1f + mag / (stride * 0.24f))) * 0.26f
                            } else {
                                if (awaitingHandoff) {
                                    val shift = handoffShiftPx
                                    rawX.coerceIn(-stride - shift, stride - shift)
                                } else {
                                    rawX.coerceIn(-stride, stride)
                                }
                            }
                            if (abs(nextX - swipeOffsetX.value) > 0.05f) {
                                swipeAnimJobRef[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) { swipeOffsetX.snapTo(nextX) }
                            }
                        }
                        MonthSlideAxis.VERTICAL -> {
                            change.consume()
                            val nextP = (verticalAnchorP - (screenY - verticalAnchorScreenY) / dragRangePx).coerceIn(0f, 1f)
                            if (abs(nextP - sheetProgress.value) > 0.0005f) {
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { sheetProgress.snapTo(nextP) }
                            }
                        }
                        null -> Unit
                    }
                }
            } finally {
                horizontalDraggingRef[0] = false
                val vel = velocityTracker.calculateVelocity()
                when (lockedAxis) {
                    MonthSlideAxis.HORIZONTAL -> if (handoffFromDate == null || handoffFromDate != latestStripDate) {
                        val stride = pageStridePx()
                        val curX = swipeOffsetX.value
                        val commitDist = stride * 0.24f
                        val goNext = releasedCleanly && latestHasNext &&
                            (curX <= -commitDist || (vel.x < -flingVxPx && curX < -slop))
                        val goPrev = releasedCleanly && latestHasPrev &&
                            (curX >= commitDist || (vel.x > flingVxPx && curX > slop))
                        when {
                            goNext -> animatePageCommit(1, initialVelX = vel.x)
                            goPrev -> animatePageCommit(-1, initialVelX = vel.x)
                            else -> animatePageRebound(if (releasedCleanly) vel.x else 0f)
                        }
                    }
                    MonthSlideAxis.VERTICAL -> {
                        val curP = sheetProgress.value
                        val target = if (!releasedCleanly) {
                            curP >= 0.5f
                        } else {
                            when {
                                vel.y < -flingVyPx -> true
                                vel.y > flingVyPx -> false
                                startProgress < 0.5f -> curP >= 0.36f
                                else -> curP >= 0.64f
                            }
                        }
                        latestOnSettleExpanded(target, if (releasedCleanly) -vel.y / dragRangePx else 0f)
                    }
                    null -> Unit
                }
            }
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { panelWidthPx.floatValue = it.width.toFloat() }
            .drawWithContent {
                val visibleH = if (landscapePane || !hasContent) {
                    size.height
                } else {
                    (collapsedHeightPx + (expandedHeightPx - collapsedHeightPx) * sheetProgress.value.coerceIn(0f, 1f))
                        .coerceIn(1f, size.height)
                }

                // 按当前实时可见高度绘制柔和外晕与暖纸磨砂底，底部圆角随拖动实时收合完整显示
                drawRoundRect(
                    color = SheetSoftHalo,
                    topLeft = haloTopLeft,
                    size = Size(size.width, visibleH + haloExtraHeightPx),
                    cornerRadius = topCornerRadius
                )
                if (clipBounds[0] != size.width || clipBounds[1] != visibleH) {
                    clipBounds[0] = size.width
                    clipBounds[1] = visibleH
                    cardClipPath.rewind()
                    cardClipPath.addRoundRect(
                        RoundRect(
                            0f,
                            0f,
                            size.width,
                            visibleH,
                            topCornerRadius,
                            topCornerRadius,
                            bottomCornerRadius,
                            bottomCornerRadius
                        )
                    )
                }
                drawPath(path = cardClipPath, brush = sheetBgBrush)
                drawLine(
                    brush = sheetGlowBrush,
                    start = glowStart,
                    end = Offset(size.width - glowInsetPx, glowYPx),
                    strokeWidth = glowStrokeWidthPx,
                    cap = StrokeCap.Round
                )
                clipRect(0f, 0f, size.width, visibleH) {
                    this@drawWithContent.drawContent()
                }
                drawPath(
                    path = cardClipPath,
                    color = SheetRimTint,
                    style = sheetRimStroke
                )
            }
            .nestedScroll(nestedCollapse)
            .then(panelGesture)
    ) {
        if (hasContent && stripDate != null) {
            val selectTouch = remember { MutableInteractionSource() }
            val handleTouch = remember { MutableInteractionSource() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (landscapePane) 8.dp else 0.dp, bottom = 10.dp)
            ) {
                if (!landscapePane) {
                    // 顶部小把手：固定 16.dp，与收起高度精确对齐
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .clickable(
                                interactionSource = handleTouch,
                                indication = null,
                                role = Role.Button,
                                onClick = { onSettleExpanded(sheetProgress.value < 0.5f, 0f) }
                            )
                            .semantics {
                                contentDescription = if (expanded) "收起当天预览" else "展开当天预览"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    val p = sheetProgress.value.coerceIn(0f, 1f)
                                    val stride = pageStridePx().coerceAtLeast(1f)
                                    val swipeFrac = if (latestReduceMotion) 0f else (swipeOffsetX.value / stride).coerceIn(-1f, 1f)
                                    val swipeMag = abs(swipeFrac)
                                    val barW = (32f + 14f * p - 4f * swipeMag).dp.toPx()
                                    val barH = (3.6f - 0.5f * p).dp.toPx()
                                    val cx = size.width * 0.5f + swipeFrac * 6.dp.toPx()
                                    val cy = size.height * 0.5f
                                    val tintT = (p + swipeMag * 0.55f).coerceIn(0f, 1f)
                                    val rest = RollPalette.InkMuted
                                    val barColor = Color(
                                        red = rest.red + (HandleAccentTint.red - rest.red) * tintT,
                                        green = rest.green + (HandleAccentTint.green - rest.green) * tintT,
                                        blue = rest.blue + (HandleAccentTint.blue - rest.blue) * tintT,
                                        alpha = 0.28f + (0.76f - 0.28f) * tintT
                                    )
                                    val radius = barH * 0.5f
                                    drawRoundRect(
                                        color = barColor,
                                        topLeft = Offset(cx - barW * 0.5f, cy - barH * 0.5f),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(radius, radius)
                                    )
                                }
                        )
                    }
                }

                // 日期、数量、跨月前后有片日箭头 + 「全选」（固定 48.dp 容纳最小触控高度）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedContent(
                        targetState = stripDate to stripShots.size,
                        contentAlignment = Alignment.CenterStart,
                        contentKey = { it.first },
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(tween(0)).togetherWith(fadeOut(tween(0))) using null
                            } else {
                                val sign = if (stripDir != 0) {
                                    stripDir.coerceIn(-1, 1)
                                } else if (targetState.first > initialState.first) {
                                    1
                                } else {
                                    -1
                                }
                                (slideInVertically(tween(200, easing = FastOutSlowInEasing)) { sign * it } +
                                    fadeIn(tween(180, easing = FastOutSlowInEasing), initialAlpha = 0.25f))
                                    .togetherWith(
                                        slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -sign * it } +
                                            fadeOut(tween(160, easing = FastOutSlowInEasing))
                                    ) using SizeTransform(clip = true) { initialSize, targetSize ->
                                    if (targetSize.width > initialSize.width) {
                                        tween(80, easing = FastOutSlowInEasing)
                                    } else {
                                        tween(200, easing = FastOutSlowInEasing)
                                    }
                                }
                            }
                        },
                        label = "strip date title"
                    ) { (target, count) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${target.monthValue}月${target.dayOfMonth}日",
                                color = RollPalette.Ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "$count 张",
                                color = RollPalette.InkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    if (hasPrevDate || hasNextDate) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            MiniStepArrow(
                                enabled = hasPrevDate,
                                contentDescription = "上一个有照片日期",
                                onClick = { animatePageCommit(-1, fromButton = true) }
                            ) { tint ->
                                RollIcons.ChevronLeft(color = tint, size = 13.dp)
                            }
                            MiniStepArrow(
                                enabled = hasNextDate,
                                contentDescription = "下一个有照片日期",
                                onClick = { animatePageCommit(1, fromButton = true) }
                            ) { tint ->
                                RollIcons.ChevronRight(color = tint, size = 13.dp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        onClick = { onSelectDay(stripDate) },
                        interactionSource = selectTouch,
                        shape = CircleShape,
                        color = RollPalette.AccentSoft,
                        modifier = Modifier
                            .pressFeedback(selectTouch)
                            .semantics {
                                contentDescription = "全选 ${stripDate.monthValue}月${stripDate.dayOfMonth}日全部照片"
                            }
                    ) {
                        Text(
                            text = "全选",
                            color = RollPalette.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // 连续双页滑动轨道：收起态按第一排精确底边裁切（不漏第二排且保留卡片底部 10dp 圆角底距），
                // 上拉时随 sheetProgress 1:1 展开揭露后续行；横向滑动时按需组合相邻有片日两页同步移动。
                val collapsedClipHPx = with(density) { (2.dp + firstRowHeight + 1.dp).toPx() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .drawWithContent {
                            if (landscapePane) {
                                clipRect {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                val p = sheetProgress.value.coerceIn(0f, 1f)
                                placedProgressRef[0] = p
                                if (p >= 0.999f) {
                                    clipRect {
                                        this@drawWithContent.drawContent()
                                    }
                                } else {
                                    val clipH = (collapsedClipHPx + (size.height - collapsedClipHPx) * p)
                                        .coerceIn(1f, size.height)
                                    clipRect(0f, 0f, size.width, clipH) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            }
                        }
                ) {
                    val pages = buildList(2) {
                        add(Triple(stripDate, stripShots, 0))
                        if (visibleAdjacentDir == 1 && nextDate != null && nextShots.isNotEmpty()) {
                            add(Triple(nextDate, nextShots, 1))
                        } else if (visibleAdjacentDir == -1 && prevDate != null && prevShots.isNotEmpty()) {
                            add(Triple(prevDate, prevShots, -1))
                        }
                    }
                    pages.forEach { (pageDay, pageShots, slotOffset) ->
                        key(pageDay) {
                            val pageGridState = remember(pageDay, gridStatesByDay) {
                                gridStatesByDay.remove(pageDay)?.also { gridStatesByDay[pageDay] = it }
                                    ?: LazyGridState().also { created ->
                                        gridStatesByDay[pageDay] = created
                                        if (gridStatesByDay.size > 6) {
                                            val oldest = gridStatesByDay.keys.firstOrNull {
                                                it != stripDate && it != pageDay
                                            }
                                            if (oldest != null) gridStatesByDay.remove(oldest)
                                        }
                                    }
                            }
                            FilmstripDayGridPage(
                                day = pageDay,
                                dayShots = pageShots,
                                isPrimary = slotOffset == 0,
                                layout = layout,
                                narrow = narrow,
                                landscapePane = landscapePane,
                                gridScrollEnabled = landscapePane || (expanded && slotOffset == 0),
                                sheetProgress = sheetProgress,
                                session = session,
                                cache = cache,
                                actions = actions,
                                onOpenDay = onOpenDay,
                                onPrimaryGridState = { gs -> activeGridStateHolder[0] = gs },
                                pageGridState = pageGridState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val tx = effectiveSwipeOffsetX()
                                        clip = true
                                        translationX = if (slotOffset == 0) tx else tx + slotOffset * pageStridePx()
                                    }
                            )
                        }
                    }
                }
            }
        } else {
            // 无照片月份：简洁安静，支持一键回到最近一次拍摄月
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (listing && latestActiveMonth == null) "正在读取拍摄日期…" else "本月无照片",
                    color = RollPalette.InkMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (latestActiveMonth != null && latestActiveMonth != currentMonth) {
                    val jumpTouch = remember { MutableInteractionSource() }
                    val jumpLabel = if (latestActiveMonth.year == currentMonth.year) {
                        "回到 ${latestActiveMonth.monthValue}月"
                    } else {
                        "回到 ${latestActiveMonth.year}年${latestActiveMonth.monthValue}月"
                    }
                    Surface(
                        onClick = { onJumpLatestMonth(latestActiveMonth) },
                        interactionSource = jumpTouch,
                        shape = CircleShape,
                        color = RollPalette.AccentSoft,
                        modifier = Modifier.pressFeedback(jumpTouch)
                    ) {
                        Text(
                            text = jumpLabel,
                            color = RollPalette.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilmstripDayGridPage(
    day: LocalDate,
    dayShots: List<Shot>,
    isPrimary: Boolean,
    layout: AlbumLayout,
    narrow: Boolean,
    landscapePane: Boolean,
    gridScrollEnabled: Boolean,
    sheetProgress: Animatable<Float, AnimationVector1D>,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    onOpenDay: (LocalDate) -> Unit,
    onPrimaryGridState: (LazyGridState) -> Unit,
    modifier: Modifier = Modifier,
    pageGridState: LazyGridState = rememberLazyGridState()
) {
    if (isPrimary) {
        SideEffect { onPrimaryGridState(pageGridState) }
    }

    Box(modifier = modifier) {
        if (layout == AlbumLayout.MOSAIC) {
            val mosaicCols = if (narrow) 3 else 4
            val spanCols = mosaicSpanCols(mosaicCols)
            val mosaicCells = remember(dayShots, mosaicCols) {
                buildMosaicCells(dayShots, mosaicCols)
            }
            val firstRowCount = remember(mosaicCells, spanCols) {
                var used = 0
                var count = 0
                for (c in mosaicCells) {
                    if (used > 0 && used + c.span > spanCols) break
                    used += c.span
                    count++
                    if (used >= spanCols) break
                }
                count.coerceAtLeast(1)
            }
            val overflowCount = (dayShots.size - firstRowCount).coerceAtLeast(0)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val gridGap = 5.dp
                val innerWidth = (maxWidth - 24.dp).coerceAtLeast(120.dp)
                val baseTileH = ((innerWidth - gridGap * (mosaicCols - 1)) / mosaicCols)
                    .coerceAtLeast(44.dp)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(spanCols),
                    state = pageGridState,
                    userScrollEnabled = gridScrollEnabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(gridGap),
                    verticalArrangement = Arrangement.spacedBy(gridGap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        count = mosaicCells.size,
                        key = { idx -> mosaicCells[idx].shot.id },
                        span = { idx -> GridItemSpan(mosaicCells[idx].span) },
                        contentType = { "shot" }
                    ) { idx ->
                        val cell = mosaicCells[idx]
                        val rowH = filmstripMosaicRowHeight(baseTileH, cell.heightFactor)
                        val showOverflow = !landscapePane && overflowCount > 0 && idx == firstRowCount - 1
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowH)
                        ) {
                            FilmstripTile(
                                shot = cell.shot,
                                session = session,
                                cache = cache,
                                actions = actions,
                                dense = cell.span <= 2,
                                onClick = { onOpenDay(day) },
                                modifier = Modifier.fillMaxSize()
                            )
                            if (showOverflow) {
                                CollapsedOverflowBadge(
                                    count = overflowCount,
                                    expandProgress = { sheetProgress.value },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val columns = if (narrow) 4 else 5
            val overflowCount = (dayShots.size - columns).coerceAtLeast(0)
            val collapsedSheet by remember(sheetProgress) {
                derivedStateOf { sheetProgress.value <= 0.001f }
            }
            val visibleCount = if (!landscapePane && !isPrimary && collapsedSheet) {
                dayShots.size.coerceAtMost(columns)
            } else {
                dayShots.size
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = pageGridState,
                userScrollEnabled = gridScrollEnabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    count = visibleCount,
                    key = { idx -> dayShots[idx].id },
                    contentType = { "shot" }
                ) { idx ->
                    val shot = dayShots[idx]
                    val showOverflow = !landscapePane && overflowCount > 0 && idx == columns - 1
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    ) {
                        FilmstripTile(
                            shot = shot,
                            session = session,
                            cache = cache,
                            actions = actions,
                            onClick = { onOpenDay(day) },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (showOverflow) {
                            CollapsedOverflowBadge(
                                count = overflowCount,
                                expandProgress = { sheetProgress.value },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedOverflowBadge(
    count: Int,
    expandProgress: () -> Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = (1f - expandProgress() * 4f).coerceIn(0f, 1f)
                shape = StripCardShape
                clip = true
            }
            .background(Color(0x781A1A18)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "+$count",
            color = RollPalette.OnDark,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun FilmstripTile(
    shot: Shot,
    session: Int,
    cache: RollMediaCache,
    actions: RollActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dense: Boolean = true
) {
    val tileTouch = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val borderStrokePx = with(density) { 0.6.dp.toPx() }
    val borderHalfPx = borderStrokePx * 0.5f
    val borderTopLeft = Offset(borderHalfPx, borderHalfPx)
    val borderRadiusPx = (with(density) { 8.dp.toPx() } - borderHalfPx).coerceAtLeast(0f)
    val borderCornerRadius = CornerRadius(borderRadiusPx, borderRadiusPx)
    val borderStroke = remember(borderStrokePx) { Stroke(width = borderStrokePx) }
    Box(
        modifier = modifier
            .pressFeedback(tileTouch)
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    color = RollPalette.Border,
                    topLeft = borderTopLeft,
                    size = Size(
                        (size.width - borderStrokePx).coerceAtLeast(0f),
                        (size.height - borderStrokePx).coerceAtLeast(0f)
                    ),
                    cornerRadius = borderCornerRadius,
                    style = borderStroke
                )
            }
            .clip(StripCardShape)
            .clickable(
                interactionSource = tileTouch,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Thumbnail(
            shot = shot,
            session = session,
            cache = cache,
            actions = actions,
            modifier = Modifier.fillMaxSize(),
            dense = dense,
            localOnly = false
        )
    }
}

@Composable
private fun MiniStepArrow(
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .alpha(if (enabled) 1f else 0.32f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        icon(RollPalette.InkSecondary)
    }
}

@Composable
private fun CalendarGlyph(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 21.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val sw = this.size.minDimension * 0.088f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height

        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.16f, h * 0.24f),
            size = Size(w * 0.68f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = stroke
        )
        drawLine(
            color = color,
            start = Offset(w * 0.34f, h * 0.15f),
            end = Offset(w * 0.34f, h * 0.30f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.66f, h * 0.15f),
            end = Offset(w * 0.66f, h * 0.30f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.18f, h * 0.43f),
            end = Offset(w * 0.82f, h * 0.43f),
            strokeWidth = sw * 0.9f,
            cap = StrokeCap.Round
        )
        val dotRadius = sw * 0.62f
        val cols = listOf(0.34f, 0.50f, 0.66f)
        val rows = listOf(0.58f, 0.72f)
        for (ry in rows) {
            for (cx in cols) {
                drawCircle(
                    color = color,
                    radius = dotRadius,
                    center = Offset(w * cx, h * ry)
                )
            }
        }
    }
}

private fun resolveDayCovers(
    date: LocalDate,
    covers: Map<LocalDate, List<Shot>>,
    dayShots: List<Shot>
): List<Shot> {
    if (dayShots.isEmpty()) return emptyList()
    val curated = covers[date]
    if (!curated.isNullOrEmpty()) {
        val matched = ArrayList<Shot>(minOf(curated.size, 3))
        if (curated.size <= 8 || dayShots.size <= 32) {
            for (candidate in curated) {
                if (matched.any { it.id == candidate.id }) continue
                val hit = dayShots.firstOrNull { it.id == candidate.id } ?: continue
                matched.add(hit)
                if (matched.size == 3) break
            }
        } else {
            val byId = HashMap<Long, Shot>(dayShots.size)
            for (shot in dayShots) byId[shot.id] = shot
            for (candidate in curated) {
                if (matched.any { it.id == candidate.id }) continue
                val hit = byId[candidate.id] ?: continue
                matched.add(hit)
                if (matched.size == 3) break
            }
        }
        if (matched.isNotEmpty()) return matched
    }
    val fallback = dayShots.firstOrNull { it.jpeg != null } ?: dayShots.first()
    return listOf(fallback)
}

private fun buildMonthCells(month: YearMonth): List<LocalDate?> {
    val firstDay = month.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1
    val totalDays = month.lengthOfMonth()
    val cells = ArrayList<LocalDate?>(42)
    repeat(leadingBlanks) { cells.add(null) }
    for (day in 1..totalDays) {
        cells.add(month.atDay(day))
    }
    while (cells.size % 7 != 0) {
        cells.add(null)
    }
    return cells
}
