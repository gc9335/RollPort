package studio.rollport.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.Shot
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

private val WeekdayLabels = listOf("一", "二", "三", "四", "五", "六", "日")
private val StackCardShape = RoundedCornerShape(5.5.dp)
private val StackInnerShape = RoundedCornerShape(4.dp)
private val StripCardShape = RoundedCornerShape(8.dp)
private val SheetFrostedShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
private val SheetTopTint = Color(0xE8FBF9F4)
private val SheetBottomTint = Color(0xD4EFEAE0)
private val SheetRimTint = Color(0x4CD4CFC2)
private val SheetGlowTint = Color(0xCCFFFFFF)
private val SheetSoftHalo = Color(0x101A1815)
private val StackShadowTint = Color(0x1E1A1A18)
private val StackBorderTint = Color(0x94D4CFC2)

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
    var stripExpanded by remember { mutableStateOf(false) }
    var landscapeLayout by remember { mutableStateOf(false) }

    // 返回优先级：先收起月份选择 -> 竖屏时再收起展开的底部面板 -> 最后退出日历
    BackHandler {
        when {
            monthPickerOpen -> monthPickerOpen = false
            !landscapeLayout && stripExpanded -> stripExpanded = false
            else -> onBack()
        }
    }

    val today = remember { LocalDate.now() }
    val scope = rememberCoroutineScope()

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
        if (monthActiveDates.isEmpty() && stripExpanded) {
            stripExpanded = false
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
                    openLift.snapTo(0f)
                    openLift.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                    onDate(date)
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

    val expandProgress by animateFloatAsState(
        targetValue = if (effectiveExpanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
        label = "filmstrip expand"
    )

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
                        stripDir = stripDir,
                        expanded = true,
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
                        compact = true,
                        onSetExpanded = {},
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

                // 主内容区（月历 + 底部弹性胶片面板）：根据可用高度平滑协作压缩与展开
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val bodyHeight = maxHeight
                    val bottomPad = if (shortScreen) 8.dp else 12.dp
                    val topGap = 6.dp
                    val collapsedSheetH = if (hasStripContent) {
                        if (shortScreen) 114.dp else 124.dp
                    } else {
                        54.dp
                    }
                    val expandedSheetH = (bodyHeight * 0.54f).coerceIn(244.dp, (bodyHeight - 130.dp).coerceAtLeast(220.dp))
                    val sheetHeight = if (hasStripContent) {
                        lerp(collapsedSheetH, expandedSheetH, expandProgress)
                    } else {
                        collapsedSheetH
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        CalendarGridStage(
                            month = displayMonth,
                            axis = slideAxis,
                            dir = slideDir,
                            userNavigated = userNavigated,
                            today = today,
                            stripDate = activeStripDate,
                            openingDate = openingDate,
                            openLift = openLift.asState(),
                            compressed = effectiveExpanded || expandProgress > 0.35f,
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
                                .weight(1f)
                                .fillMaxWidth()
                        )

                        BottomFilmstripPanel(
                            stripDate = activeStripDate,
                            stripShots = activeStripShots,
                            stripDir = stripDir,
                            expanded = effectiveExpanded,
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
                            compact = shortScreen,
                            onSetExpanded = { target ->
                                if (hasStripContent) stripExpanded = target
                            },
                            onStepDate = stepActiveDate,
                            onSelectDay = onSelectDay,
                            onOpenDay = onDate,
                            onJumpLatestMonth = { target -> navigateToMonth(target, MonthSlideAxis.HORIZONTAL) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPad)
                                .padding(top = topGap, bottom = bottomPad)
                                .height(sheetHeight)
                        )
                    }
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
    val dragX = remember { mutableFloatStateOf(0f) }
    val dragY = remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier = modifier) {
        val gridContentWidth = (maxWidth - horizontalPad * 2).coerceAtLeast(200.dp)
        val cellWidth = (gridContentWidth - cellGap * 6) / 7f
        val availableHeight = (maxHeight - 8.dp).coerceAtLeast(60.dp)
        val currentWeekCount = remember(month) { buildMonthCells(month).size / 7 }

        // 底部半屏展开时自然压缩：常规屏收紧行距与小封面仍见全月；若单行过扁则折叠到当前选中周确保辨识度
        val foldToSelectedWeek = compressed && availableHeight < 38.dp * currentWeekCount
        val minRowHeight = when {
            foldToSelectedWeek -> 58.dp
            compressed -> 36.dp
            narrow -> 64.dp
            else -> 68.dp
        }
        val rowSpacing = when {
            compressed -> 1.5.dp
            currentWeekCount >= 6 -> 3.dp
            else -> 5.dp
        }
        val effectiveRows = if (foldToSelectedWeek) 1 else currentWeekCount
        val needsVerticalScroll = !foldToSelectedWeek &&
            availableHeight < minRowHeight * effectiveRows + rowSpacing * (effectiveRows - 1)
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
                    val sign = dir.coerceIn(-1, 1).let { if (it == 0) 1 else it }
                    when (axis) {
                        MonthSlideAxis.HORIZONTAL -> {
                            (slideInHorizontally(tween(225, easing = FastOutSlowInEasing)) { sign * it / 5 } +
                                fadeIn(tween(175, 25)))
                                .togetherWith(
                                    slideOutHorizontally(tween(155, easing = FastOutSlowInEasing)) { -sign * it / 5 } +
                                        fadeOut(tween(120))
                                )
                        }
                        MonthSlideAxis.VERTICAL -> {
                            (slideInVertically(tween(225, easing = FastOutSlowInEasing)) { sign * it / 5 } +
                                fadeIn(tween(175, 25)))
                                .togetherWith(
                                    slideOutVertically(tween(155, easing = FastOutSlowInEasing)) { -sign * it / 5 } +
                                        fadeOut(tween(120))
                                )
                        }
                    }
                },
                label = "calendar month grid"
            ) { targetMonth ->
                val settle = remember(targetMonth) { Animatable(if (userNavigated) 0.42f else 1f) }
                LaunchedEffect(targetMonth) {
                    if (settle.value < 1f) {
                        settle.animateTo(1f, tween(235, easing = FastOutSlowInEasing))
                    }
                }

                val cells = remember(targetMonth) { buildMonthCells(targetMonth) }
                val allRows = remember(cells) { cells.chunked(7) }
                val rows = remember(allRows, foldToSelectedWeek, stripDate, today) {
                    if (!foldToSelectedWeek) {
                        allRows
                    } else {
                        val focus = stripDate ?: today
                        val found = allRows.firstOrNull { week -> week.any { it == focus } }
                        listOf(found ?: allRows.first())
                    }
                }
                val rowGap = when {
                    compressed -> 1.5.dp
                    rows.size >= 6 -> 3.dp
                    else -> 5.dp
                }
                val computedRowHeight = if (needsVerticalScroll) {
                    minRowHeight
                } else {
                    val maxH = if (foldToSelectedWeek) 76.dp else if (compressed) 58.dp else 94.dp
                    ((availableHeight - rowGap * (rows.size - 1)) / rows.size).coerceIn(minRowHeight, maxH)
                }
                val badgeHeight = if (compressed && !foldToSelectedWeek) 18.dp else 20.dp
                val fanUnit = minOf(cellWidth, (computedRowHeight - badgeHeight - 4.dp).coerceAtLeast(18.dp))

                val shotsForMonth = remember(shotsByDate, targetMonth) {
                    val map = HashMap<Int, List<Shot>>()
                    for ((date, list) in shotsByDate) {
                        if (date.year == targetMonth.year && date.month == targetMonth.month) {
                            map[date.dayOfMonth] = list
                        }
                    }
                    map
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(rowGap)
                ) {
                    rows.forEach { week ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(computedRowHeight),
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
                                        compactBadge = compressed && !foldToSelectedWeek,
                                        session = session,
                                        cache = cache,
                                        actions = actions,
                                        monthSettle = settle.asState(),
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
    val chevronAngle = animateFloatAsState(
        targetValue = if (pickerOpen) 180f else 0f,
        animationSpec = tween(190, easing = FastOutSlowInEasing),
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
                        val sign = if (targetState > initialState) 1 else -1
                        (slideInVertically(tween(210)) { sign * it } + fadeIn(tween(160)))
                            .togetherWith(slideOutVertically(tween(150)) { -sign * it } + fadeOut(tween(110)))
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
                        transitionSpec = {
                            val sign = dir.coerceIn(-1, 1).let { if (it == 0) 1 else it }
                            when (axis) {
                                MonthSlideAxis.VERTICAL -> {
                                    (slideInVertically(tween(210, easing = FastOutSlowInEasing)) { sign * it / 2 } +
                                        fadeIn(tween(160, 20)))
                                        .togetherWith(
                                            slideOutVertically(tween(145)) { -sign * it / 2 } + fadeOut(tween(110))
                                        )
                                }
                                MonthSlideAxis.HORIZONTAL -> {
                                    (slideInHorizontally(tween(210, easing = FastOutSlowInEasing)) { sign * it / 3 } +
                                        fadeIn(tween(160, 20)))
                                        .togetherWith(
                                            slideOutHorizontally(tween(145)) { -sign * it / 3 } + fadeOut(tween(110))
                                        )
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
    val touch = remember { MutableInteractionSource() }

    val cellModifier = modifier
        .clipToBounds()
        .semantics(mergeDescendants = true) { contentDescription = description }
        .then(
            if (hasPhotos) {
                Modifier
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

        Spacer(modifier = Modifier.height(if (compactBadge) 1.dp else 2.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            if (hasPhotos) {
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
            val borderWidth = if (covers.size == 1) 1.4.dp else if (isPrimary) 1.15.dp else 0.9.dp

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
                        val boost = if (isPrimary) 1f + 0.08f * lift else 1f + 0.03f * lift
                        scaleX = boost
                        scaleY = boost
                    }
                    .drawBehind {
                        val radius = 5.5.dp.toPx()
                        val shadowDy = (if (isPrimary) 1.4.dp else 0.8.dp).toPx()
                        val shadowDx = (if (isPrimary) 0.35.dp else 0.15.dp).toPx()
                        drawRoundRect(
                            color = StackShadowTint,
                            topLeft = Offset(shadowDx, shadowDy),
                            size = size,
                            cornerRadius = CornerRadius(radius, radius)
                        )
                        drawRoundRect(
                            color = StackBorderTint,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = CornerRadius(radius, radius),
                            style = Stroke(width = 0.55.dp.toPx())
                        )
                    }
                    .clip(StackCardShape)
                    .background(Color.White)
                    .padding(borderWidth)
                    .clip(StackInnerShape)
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

@Composable
private fun BottomFilmstripPanel(
    stripDate: LocalDate?,
    stripShots: List<Shot>,
    stripDir: Int,
    expanded: Boolean,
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
    compact: Boolean,
    onSetExpanded: (Boolean) -> Unit,
    onStepDate: (Int) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onJumpLatestMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    landscapePane: Boolean = false
) {
    val hasContent = stripDate != null && stripShots.isNotEmpty()
    val density = LocalDensity.current
    val gridState: LazyGridState = rememberLazyGridState()

    val latestExpanded by rememberUpdatedState(expanded)
    val latestOnSetExpanded by rememberUpdatedState(onSetExpanded)
    val latestOnStepDate by rememberUpdatedState(onStepDate)
    val latestHasPrev by rememberUpdatedState(hasPrevDate)
    val latestHasNext by rememberUpdatedState(hasNextDate)

    // 仅在 graphicsLayer 读取的实时拖动阻尼偏移，零逐帧重组
    val sheetDragX = remember { mutableFloatStateOf(0f) }
    val sheetDragY = remember { mutableFloatStateOf(0f) }
    val gridPullDownPx = remember { mutableFloatStateOf(0f) }

    // 换日后将展开网格平滑归顶
    LaunchedEffect(stripDate) {
        if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
            gridState.scrollToItem(0)
        }
        gridPullDownPx.floatValue = 0f
    }

    // 展开态多行网格：仅当滚到最顶部时继续下拉才累加收起，不抢正常竖向浏览
    val collapsePx = with(density) { 46.dp.toPx() }
    val nestedCollapse = remember(gridState, collapsePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && gridPullDownPx.floatValue > 0f && available.y < 0f) {
                    val next = (gridPullDownPx.floatValue + available.y).coerceAtLeast(0f)
                    val used = gridPullDownPx.floatValue - next
                    gridPullDownPx.floatValue = next
                    sheetDragY.floatValue = (next * 0.35f).coerceIn(0f, 36f)
                    return Offset(0f, -used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (
                    !landscapePane &&
                    latestExpanded &&
                    source == NestedScrollSource.Drag &&
                    available.y > 0f &&
                    gridState.firstVisibleItemIndex == 0 &&
                    gridState.firstVisibleItemScrollOffset == 0
                ) {
                    gridPullDownPx.floatValue += available.y
                    sheetDragY.floatValue = (gridPullDownPx.floatValue * 0.35f).coerceIn(0f, 40f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val pulled = gridPullDownPx.floatValue
                gridPullDownPx.floatValue = 0f
                sheetDragY.floatValue = 0f
                if (latestExpanded && pulled >= collapsePx) {
                    latestOnSetExpanded(false)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                gridPullDownPx.floatValue = 0f
                sheetDragY.floatValue = 0f
                return Velocity.Zero
            }
        }
    }

    // 整块底部面板手势（含缩略图区）：
    // - 两种状态均支持左右滑跨月切日（左滑下一个有片日、右滑上一个有片日，到边界不循环）
    // - 收起态任意位置上滑展开；展开态把手/标题区下拉收起（网格区下拉交由 nestedCollapse 顶置判定）
    val panelGesture = Modifier.pointerInput(hasContent) {
        if (!hasContent) return@pointerInput
        val slop = viewConfiguration.touchSlop * 1.25f
        val verticalThreshold = 34.dp.toPx()
        val horizontalThreshold = 38.dp.toPx()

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
                    if (absX > slop && absX > absY * 1.2f) {
                        lockedAxis = MonthSlideAxis.HORIZONTAL
                    } else if (!landscapePane && absY > slop && absY > absX * 1.2f) {
                        val wantsExpand = !latestExpanded && totalDy < 0f
                        val wantsCollapse = latestExpanded && totalDy > 0f
                        if (wantsExpand || wantsCollapse) {
                            lockedAxis = MonthSlideAxis.VERTICAL
                        }
                    }
                }

                when (lockedAxis) {
                    MonthSlideAxis.HORIZONTAL -> {
                        change.consume()
                        val blockedEdge = (totalDx < 0f && !latestHasNext) || (totalDx > 0f && !latestHasPrev)
                        val factor = if (blockedEdge) 0.08f else 0.24f
                        sheetDragX.floatValue = (totalDx * factor).coerceIn(-34f, 34f)
                        sheetDragY.floatValue = 0f
                    }
                    MonthSlideAxis.VERTICAL -> {
                        change.consume()
                        sheetDragY.floatValue = (totalDy * 0.24f).coerceIn(-28f, 34f)
                        sheetDragX.floatValue = 0f
                    }
                    null -> Unit
                }
            }

            sheetDragX.floatValue = 0f
            sheetDragY.floatValue = 0f

            when (lockedAxis) {
                MonthSlideAxis.HORIZONTAL -> {
                    if (abs(totalDx) >= horizontalThreshold) {
                        // 左滑跳下一个有照片日期 (+1)，右滑跳上一个有照片日期 (-1)
                        latestOnStepDate(if (totalDx < 0f) 1 else -1)
                    }
                }
                MonthSlideAxis.VERTICAL -> {
                    if (!latestExpanded && totalDy <= -verticalThreshold) {
                        latestOnSetExpanded(true)
                    } else if (latestExpanded && totalDy >= verticalThreshold) {
                        latestOnSetExpanded(false)
                    }
                }
                null -> Unit
            }
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = sheetDragY.floatValue
            }
            .drawBehind {
                val topR = 22.dp.toPx()
                // 柔和极淡外晕，自然融于暖纸背景而无生硬白卡感
                drawRoundRect(
                    color = SheetSoftHalo,
                    topLeft = Offset(0f, (-1.5).dp.toPx()),
                    size = Size(size.width, size.height + 2.dp.toPx()),
                    cornerRadius = CornerRadius(topR, topR)
                )
                // 半透明暖纸磨砂微渐变，不模糊文字与照片，零每帧高斯模糊开销
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to SheetTopTint,
                        1f to SheetBottomTint
                    ),
                    size = size,
                    cornerRadius = CornerRadius(topR, topR)
                )
                // 柔和顶部边光与极细微轮廓
                drawLine(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.18f to SheetGlowTint,
                        0.82f to SheetGlowTint,
                        1f to Color.Transparent
                    ),
                    start = Offset(topR * 0.7f, 0.7.dp.toPx()),
                    end = Offset(size.width - topR * 0.7f, 0.7.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawRoundRect(
                    color = SheetRimTint,
                    size = size,
                    cornerRadius = CornerRadius(topR, topR),
                    style = Stroke(width = 0.6.dp.toPx())
                )
            }
            .clip(SheetFrostedShape)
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
                    // 顶部小把手：点击切换展开/收起
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = handleTouch,
                                indication = null,
                                role = Role.Button,
                                onClick = { onSetExpanded(!expanded) }
                            )
                            .semantics {
                                contentDescription = if (expanded) "收起当天预览" else "展开当天预览"
                            }
                            .padding(top = 7.dp, bottom = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(3.6.dp)
                                .clip(CircleShape)
                                .background(RollPalette.InkMuted.copy(alpha = 0.28f))
                        )
                    }
                }

                // 日期、数量、跨月前后有片日箭头 + 「全选」
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedContent(
                        targetState = stripDate to stripShots.size,
                        contentKey = { it.first },
                        transitionSpec = {
                            val sign = stripDir.coerceIn(-1, 1).let { if (it == 0) 1 else it }
                            (slideInHorizontally(tween(170, easing = FastOutSlowInEasing)) { sign * it / 4 } +
                                fadeIn(tween(130)))
                                .togetherWith(
                                    slideOutHorizontally(tween(115)) { -sign * it / 4 } + fadeOut(tween(95))
                                )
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
                                onClick = { onStepDate(-1) }
                            ) { tint ->
                                RollIcons.ChevronLeft(color = tint, size = 13.dp)
                            }
                            MiniStepArrow(
                                enabled = hasNextDate,
                                contentDescription = "下一个有照片日期",
                                onClick = { onStepDate(1) }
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

                Spacer(modifier = Modifier.height(7.dp))

                // 换日带短促水平过渡，支持跟随横向拖动的轻微跟手偏移
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .graphicsLayer {
                            translationX = sheetDragX.floatValue
                        }
                ) {
                    AnimatedContent(
                        targetState = stripDate to stripShots,
                        contentKey = { it.first },
                        transitionSpec = {
                            val sign = stripDir.coerceIn(-1, 1).let { if (it == 0) 1 else it }
                            (slideInHorizontally(tween(185, easing = FastOutSlowInEasing)) { sign * it / 5 } +
                                fadeIn(tween(140, 20)))
                                .togetherWith(
                                    slideOutHorizontally(tween(125, easing = FastOutSlowInEasing)) { -sign * it / 5 } +
                                        fadeOut(tween(100))
                                )
                        },
                        label = "filmstrip day content"
                    ) { (day, dayShots) ->
                        if (expanded) {
                            val isMosaic = layout == AlbumLayout.MOSAIC
                            if (isMosaic) {
                                val mosaicCols = if (narrow) 3 else 4
                                val spanCols = mosaicSpanCols(mosaicCols)
                                val mosaicCells = remember(dayShots, mosaicCols) {
                                    buildMosaicCells(dayShots, mosaicCols)
                                }
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val gridGap = 5.dp
                                    val innerWidth = (maxWidth - 24.dp).coerceAtLeast(120.dp)
                                    val baseTileH = ((innerWidth - gridGap * (mosaicCols - 1)) / mosaicCols)
                                        .coerceAtLeast(44.dp)
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(spanCols),
                                        state = gridState,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(gridGap),
                                        verticalArrangement = Arrangement.spacedBy(gridGap),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(
                                            items = mosaicCells,
                                            key = { it.shot.id },
                                            span = { GridItemSpan(it.span) },
                                            contentType = { "shot" }
                                        ) { cell ->
                                            val rowH = (baseTileH * cell.heightFactor).coerceAtLeast(44.dp)
                                            FilmstripTile(
                                                shot = cell.shot,
                                                session = session,
                                                cache = cache,
                                                actions = actions,
                                                dense = cell.span <= 2,
                                                onClick = { onOpenDay(day) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(rowH)
                                            )
                                        }
                                    }
                                }
                            } else {
                                val columns = if (narrow) 4 else 5
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(columns),
                                    state = gridState,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(dayShots, key = { it.id }, contentType = { "shot" }) { shot ->
                                        FilmstripTile(
                                            shot = shot,
                                            session = session,
                                            cache = cache,
                                            actions = actions,
                                            onClick = { onOpenDay(day) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1f)
                                        )
                                    }
                                }
                            }
                        } else if (layout == AlbumLayout.MOSAIC) {
                            val maxSlots = if (narrow) 4 else 5
                            val visibleShots = remember(dayShots, maxSlots) { dayShots.take(maxSlots) }
                            val overflowCount = (dayShots.size - maxSlots).coerceAtLeast(0)
                            val (weights, trailingBlank) = remember(visibleShots.size, maxSlots) {
                                collapsedMosaicWeights(visibleShots.size, maxSlots)
                            }
                            val thumbHeight = if (compact) 50.dp else 56.dp

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                visibleShots.forEachIndexed { index, shot ->
                                    val w = weights.getOrElse(index) { 1f }
                                    val isLastOverflow = overflowCount > 0 && index == visibleShots.lastIndex
                                    Box(
                                        modifier = Modifier
                                            .weight(w)
                                            .height(thumbHeight)
                                    ) {
                                        FilmstripTile(
                                            shot = shot,
                                            session = session,
                                            cache = cache,
                                            actions = actions,
                                            dense = w < 1.3f,
                                            onClick = { onOpenDay(day) },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (isLastOverflow) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(StripCardShape)
                                                    .background(Color(0x781A1A18)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "+$overflowCount",
                                                    color = RollPalette.OnDark,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                if (trailingBlank > 0f) {
                                    Spacer(modifier = Modifier.weight(trailingBlank))
                                }
                            }
                        } else {
                            // 收起态预览一行（固定 5 列静态排布，确保在缩略图上左右滑也能零冲突切日）
                            val previewSlots = if (narrow) 5 else 6
                            val visibleShots = remember(dayShots, previewSlots) { dayShots.take(previewSlots) }
                            val overflowCount = (dayShots.size - previewSlots).coerceAtLeast(0)
                            val thumbSize = if (compact) 48.dp else 54.dp

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                visibleShots.forEachIndexed { index, shot ->
                                    val isLastOverflow = overflowCount > 0 && index == visibleShots.lastIndex
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(thumbSize)
                                    ) {
                                        FilmstripTile(
                                            shot = shot,
                                            session = session,
                                            cache = cache,
                                            actions = actions,
                                            onClick = { onOpenDay(day) },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (isLastOverflow) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(StripCardShape)
                                                    .background(Color(0x781A1A18)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "+$overflowCount",
                                                    color = RollPalette.OnDark,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                // 照片不足一行时补空白对齐，保持等宽秩序
                                val blanks = previewSlots - visibleShots.size
                                repeat(blanks) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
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
    Box(
        modifier = modifier
            .pressFeedback(tileTouch)
            .clip(StripCardShape)
            .border(0.6.dp, RollPalette.Border, StripCardShape)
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
    val curated = covers[date]
    if (!curated.isNullOrEmpty()) return curated
    val fallback = dayShots.firstOrNull { it.jpeg != null } ?: dayShots.firstOrNull()
    return if (fallback != null) listOf(fallback) else emptyList()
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
