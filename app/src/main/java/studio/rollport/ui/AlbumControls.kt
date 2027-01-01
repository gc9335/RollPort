package studio.rollport.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.rollport.DownloadFormat
import studio.rollport.LiveMode
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.Shot
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class Period(val label: String) { ALL("全部"), MONTH("按月"), DAY("按日") }
internal enum class AlbumLayout(val label: String) { GRID("等大网格"), MOSAIC("拼图墙") }

internal data class ZoomAnchor(
    val id: Long,
    val targetY: Float,
    val relativeY: Float = 0.5f,
    val generation: Int = 0,
    val fromDensity: Float = 0f,
    val fromLayout: AlbumLayout? = null,
    val pinTop: Boolean = false
)

internal data class ScrollTopRequest(
    val id: Int,
    val target: LazyGridState
)

private const val ALBUM_PREFS = "album_ui"
private const val KEY_LAYOUT = "layout"
private const val KEY_DENSITY = "density"
private const val KEY_FOLD_BURSTS = "fold_bursts"

@Stable
internal class AlbumNavigation(context: Context? = null) {
    private val prefs = context?.applicationContext?.getSharedPreferences(ALBUM_PREFS, Context.MODE_PRIVATE)

    var period by mutableStateOf(Period.DAY)
    var layout by mutableStateOf(loadLayout())
        private set
    var density by mutableFloatStateOf(loadDensity())
        private set
    private val foldBurstsState = mutableStateOf(prefs?.getBoolean(KEY_FOLD_BURSTS, true) ?: true)
    var foldBursts: Boolean
        get() = foldBurstsState.value
        set(value) {
            if (foldBurstsState.value == value) return
            foldBurstsState.value = value
            prefs?.edit()?.putBoolean(KEY_FOLD_BURSTS, value)?.apply()
        }
    var expandedBursts by mutableStateOf<Set<Long>>(emptySet())
    var liveDialogOpen by mutableStateOf(false)
    var nefDialogOpen by mutableStateOf(false)

    fun toggleBurst(id: Long) {
        expandedBursts = if (id in expandedBursts) expandedBursts - id else expandedBursts + id
    }

    val columns: Int get() = density.roundToInt().coerceIn(2, 8)

    private val timelineGrid = LazyGridState()
    private var focusGrid by mutableStateOf(LazyGridState())
    val dayGrid get() = if (focusedDay == null) timelineGrid else focusGrid

    val monthOverviewGrid = LazyGridState()
    private val monthGrids = HashMap<YearMonth?, LazyGridState>()
    var monthGrid by mutableStateOf(LazyGridState())
        private set
    var month by mutableStateOf<YearMonth?>(null)
        private set
    private var monthDetailStored by mutableStateOf(false)
    // 仅在按月视图且非日历单日聚焦时暴露为月详情态，切去全部/按日时不影响返回键与侧滑，切回按月时无缝还原当月详情与滚动位置
    val monthDetailOpen: Boolean
        get() = period == Period.MONTH && monthDetailStored && focusedDay == null

    val inMonthOverview: Boolean get() = period == Period.MONTH && !monthDetailStored && focusedDay == null

    val allGrid = LazyGridState()

    var focusedDay by mutableStateOf<LocalDate?>(null)
        private set
    private var beforeCalendar = Period.DAY
    var calendarOpen by mutableStateOf(false)
    var calendarStart by mutableStateOf<LocalDate?>(null)

    var jump by mutableStateOf<LocalDate?>(null)
    var zoomAnchor by mutableStateOf<ZoomAnchor?>(null)
    var scrollTopRequest by mutableStateOf<ScrollTopRequest?>(null)
    var lastSelectedDate by mutableStateOf<LocalDate?>(null)
    var pinching by mutableStateOf(false)
    var lastStartPadPx by mutableFloatStateOf(0f)
    // 非 State 的实时网格容器坐标与横滑位移（仅在点击/绘制阶段读取，滚动和拖拽中零重组）
    var gridRootLeftPx: Float = 0f
    var gridRootTopPx: Float = 0f
    var timelineTranslationX: Float = 0f
    var lastTileCornerDp: Dp = 7.dp
    val swipeOffsetPx = mutableFloatStateOf(0f)
    private var zoomGeneration = 0
    private var scrollTopSeq = 0

    private fun gridForMonth(value: YearMonth?): LazyGridState =
        monthGrids.getOrPut(value) { LazyGridState() }

    fun requestScrollToTop() {
        val target = grid
        if (target.firstVisibleItemIndex == 0 && target.firstVisibleItemScrollOffset == 0) return
        zoomAnchor = null
        jump = null
        scrollTopRequest = ScrollTopRequest(++scrollTopSeq, target)
    }

    fun findTileBoundsInRoot(shotId: Long): Rect? {
        if (inMonthOverview) return null
        val tile = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == shotId } ?: return null
        if (tile.size.width <= 0 || tile.size.height <= 0) return null
        val left = gridRootLeftPx + tile.offset.x.toFloat() + lastStartPadPx
        val top = gridRootTopPx + tile.offset.y.toFloat()
        return Rect(left, top, left + tile.size.width.toFloat(), top + tile.size.height.toFloat())
    }

    val grid: LazyGridState
        get() = when {
            focusedDay != null -> focusGrid
            period == Period.ALL -> allGrid
            period == Period.MONTH -> if (monthDetailOpen) monthGrid else monthOverviewGrid
            else -> timelineGrid
        }

    private fun loadLayout(): AlbumLayout {
        val raw = prefs?.getString(KEY_LAYOUT, null)
        return AlbumLayout.entries.firstOrNull { it.name == raw } ?: AlbumLayout.GRID
    }

    private fun loadDensity(): Float {
        val raw = prefs?.getFloat(KEY_DENSITY, 3f) ?: 3f
        return if (raw.isFinite()) raw.coerceIn(2f, 8f) else 3f
    }

    fun persistAppearance() {
        prefs?.edit()
            ?.putString(KEY_LAYOUT, layout.name)
            ?.putFloat(KEY_DENSITY, density.coerceIn(2f, 8f))
            ?.apply()
    }

    fun visibleDate(shots: List<Shot>): LocalDate? {
        focusedDay?.let { return it }
        if (inMonthOverview) return lastSelectedDate ?: shots.firstOrNull()?.date
        val info = grid.layoutInfo
        val items = info.visibleItemsInfo
        if (items.isEmpty()) return lastSelectedDate ?: shots.firstOrNull()?.date

        // 先用 O(1) 下标直命中，避免 O(visible * N) 嵌套全表遍历
        var idToDate: HashMap<Long, LocalDate?>? = null
        fun dateOf(itemIndex: Int, id: Long): LocalDate? {
            val direct = shots.getOrNull(itemIndex)
            if (direct != null && direct.id == id) return direct.date
            val map = idToDate ?: HashMap<Long, LocalDate?>(shots.size * 2).also { m ->
                for (shot in shots) m[shot.id] = shot.date
                idToDate = m
            }
            return map[id]
        }

        lastSelectedDate?.let { picked ->
            val pickedVisible = items.any { item ->
                val id = item.key as? Long ?: return@any false
                dateOf(item.index, id) == picked
            }
            if (pickedVisible || (!grid.canScrollForward && grid.canScrollBackward)) return picked
        }
        val targetItem = if (grid.canScrollBackward && !grid.canScrollForward) {
            items.lastOrNull { it.key is Long }
        } else {
            items.firstOrNull { it.key is Long }
        }
        val targetId = targetItem?.key as? Long
        return if (targetId != null) {
            dateOf(targetItem.index, targetId) ?: shots.firstOrNull()?.date
        } else {
            shots.firstOrNull()?.date
        }
    }

    fun markFocusedDate(date: LocalDate?) {
        if (date != null) lastSelectedDate = date
    }

    fun showCalendar(state: RollState) {
        calendarStart = visibleDate(state.shots)
        calendarOpen = true
    }

    fun focus(date: LocalDate) {
        if (focusedDay == null) beforeCalendar = period
        focusedDay = date
        lastSelectedDate = date
        focusGrid = LazyGridState()
        period = Period.DAY
        jump = null
        zoomAnchor = null
        scrollTopRequest = null
        calendarOpen = false
    }

    fun leaveDay() {
        focusedDay = null
        period = beforeCalendar
        zoomAnchor = null
        jump = null
        scrollTopRequest = null
    }

    fun openMonthDetail(value: YearMonth?) {
        month = value
        monthDetailStored = true
        monthGrid = gridForMonth(value)
        zoomAnchor = null
        jump = null
        scrollTopRequest = null
        lastSelectedDate = null
    }

    fun chooseMonth(value: YearMonth?) {
        if (month != value || !monthDetailStored) {
            month = value
            monthDetailStored = true
            monthGrid = gridForMonth(value)
            zoomAnchor = null
            jump = null
            scrollTopRequest = null
            lastSelectedDate = null
        }
    }

    fun leaveMonthDetail() {
        monthDetailStored = false
        zoomAnchor = null
        jump = null
        scrollTopRequest = null
        lastSelectedDate = null
    }

    fun open(next: Period, currentShots: List<Shot>) {
        // 单点已选中标签（含月详情单点「按月」、聚焦当天单点「按日」）不退出当前子视图也不回顶，退出交给返回入口
        if (next == period) return
        focusedDay = null
        monthDetailStored = false
        zoomAnchor = null
        scrollTopRequest = null
        lastSelectedDate = null
        jump = null
        period = next
    }

    private fun isAtListTop(): Boolean =
        grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset <= 2

    fun setLayoutMode(next: AlbumLayout) {
        if (next == layout) return
        val prevLayout = layout
        if (!inMonthOverview) {
            if (isAtListTop()) {
                zoomAnchor = ZoomAnchor(
                    id = 0L,
                    targetY = 0f,
                    relativeY = 0f,
                    generation = ++zoomGeneration,
                    fromDensity = density,
                    fromLayout = prevLayout,
                    pinTop = true
                )
            } else {
                val info = grid.layoutInfo
                val pivot = Offset(info.viewportSize.width / 2f, info.viewportSize.height / 2f)
                val item = info.visibleItemsInfo.filter { it.key is Long }.minByOrNull {
                    val center = Offset(it.offset.x + lastStartPadPx + it.size.width / 2f, it.offset.y + it.size.height / 2f)
                    (center - pivot).getDistanceSquared()
                }
                if (item != null) {
                    zoomAnchor = ZoomAnchor(
                        id = item.key as Long,
                        targetY = item.offset.y + item.size.height / 2f,
                        relativeY = 0.5f,
                        generation = ++zoomGeneration,
                        fromDensity = density,
                        fromLayout = prevLayout
                    )
                }
            }
        }
        layout = next
        persistAppearance()
    }

    fun commitDensity(
        targetDensity: Float,
        anchorId: Long?,
        targetY: Float,
        relativeY: Float,
        persist: Boolean
    ) {
        val clamped = targetDensity.coerceIn(2f, 8f)
        val prevDensity = density
        if (anchorId != null && abs(clamped - prevDensity) > 0.002f) {
            zoomAnchor = ZoomAnchor(
                id = anchorId,
                targetY = targetY,
                relativeY = relativeY.coerceIn(0f, 1f),
                generation = ++zoomGeneration,
                fromDensity = prevDensity,
                fromLayout = layout
            )
        }
        density = clamped
        if (persist) persistAppearance()
    }

    fun resize(count: Int, focus: Offset? = null, persist: Boolean = true) {
        val target = count.toFloat().coerceIn(2f, 8f)
        val prevDensity = density
        if (abs(target - prevDensity) > 0.005f) {
            if (!inMonthOverview) {
                if (focus == null && isAtListTop()) {
                    zoomAnchor = ZoomAnchor(
                        id = 0L,
                        targetY = 0f,
                        relativeY = 0f,
                        generation = ++zoomGeneration,
                        fromDensity = prevDensity,
                        fromLayout = layout,
                        pinTop = true
                    )
                } else {
                    val info = grid.layoutInfo
                    val pivot = focus ?: Offset(info.viewportSize.width / 2f, info.viewportSize.height / 2f)
                    val item = info.visibleItemsInfo.filter { it.key is Long }.minByOrNull {
                        val center = Offset(it.offset.x + lastStartPadPx + it.size.width / 2f, it.offset.y + it.size.height / 2f)
                        (center - pivot).getDistanceSquared()
                    }
                    if (item != null) {
                        val relY = ((pivot.y - item.offset.y) / item.size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        zoomAnchor = ZoomAnchor(
                            id = item.key as Long,
                            targetY = pivot.y,
                            relativeY = relY,
                            generation = ++zoomGeneration,
                            fromDensity = prevDensity,
                            fromLayout = layout
                        )
                    }
                }
            }
            density = target
        }
        if (persist) persistAppearance()
    }
}

@Composable
internal fun rememberAlbumNavigation(session: Int, startTab: studio.rollport.StartTab): AlbumNavigation {
    val context = LocalContext.current
    return remember(session, context) {
        AlbumNavigation(context).apply { period = Period.valueOf(startTab.name) }
    }
}

@Composable
internal fun SlidingTabs(
    labels: List<String>,
    active: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDoubleTapActive: ((Int) -> Unit)? = null
) {
    val reduceMotion = LocalReduceMotion.current
    val doubleTapTimeout = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTapIndex by remember { mutableIntStateOf(-1) }
    var lastTapUptime by remember { mutableLongStateOf(0L) }
    val position = animateFloatAsState(
        active.toFloat(),
        if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = 620f),
        label = "tab"
    )
    val height = if (compact) 34.dp else 40.dp
    Surface(
        modifier = modifier,
        color = RollPalette.Surface,
        shape = CircleShape,
        border = BorderStroke(0.7.dp, RollPalette.Border),
        shadowElevation = if (compact) 0.dp else 7.dp
    ) {
        BoxWithConstraints(Modifier.padding(4.dp)) {
            val cell = maxWidth / labels.size.toFloat()
            Box(
                Modifier
                    .graphicsLayer { translationX = cell.toPx() * position.value }
                    .width(cell)
                    .height(height)
                    .background(RollPalette.AccentSoft, CircleShape)
            )
            Row {
                labels.forEachIndexed { i, text ->
                    val color by animateColorAsState(
                        if (i != active) RollPalette.InkSecondary else RollPalette.Accent,
                        if (reduceMotion) snap() else tween(150, easing = SmoothEasing),
                        label = "tab label"
                    )
                    Box(
                        Modifier
                            .width(cell)
                            .height(height)
                            .clip(CircleShape)
                            .selectable(active == i, role = Role.Tab) {
                                if (onDoubleTapActive == null) {
                                    onSelect(i)
                                } else {
                                    val now = android.os.SystemClock.uptimeMillis()
                                    val isSecondTap = i == lastTapIndex && (now - lastTapUptime) <= doubleTapTimeout
                                    if (isSecondTap && i == active) {
                                        lastTapIndex = -1
                                        lastTapUptime = 0L
                                        onDoubleTapActive(i)
                                    } else {
                                        lastTapIndex = i
                                        lastTapUptime = now
                                        onSelect(i)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text, color = color, maxLines = 1, fontFamily = RollSans,
                            fontSize = if (compact) 12.sp else 14.sp,
                            fontWeight = if (active == i) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FormatChoice(
    value: DownloadFormat,
    onChange: (DownloadFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    SlidingTabs(
        labels = listOf("JPG", "JPG + NEF"), active = value.ordinal,
        onSelect = { onChange(DownloadFormat.entries[it]) },
        modifier = modifier.width(206.dp), compact = true
    )
}

@Composable
internal fun AlbumHeader(
    state: RollState,
    actions: RollActions,
    onSelect: () -> Unit,
    album: AlbumNavigation,
    onLeaveSubView: (() -> Unit)?,
    modifier: Modifier = Modifier,
    leaveDescription: String = "返回相册",
    compact: Boolean = false,
    filterActive: Boolean = false,
    onSearch: (() -> Unit)? = null
) {
    val canSelect = state.shots.isNotEmpty() && !album.inMonthOverview
    val camera = state.camera.substringBefore(" · ")
    val liveActive = state.liveMode != LiveMode.OFF || state.liveStarting

    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 7.dp)
    ) {
        if (onLeaveSubView != null) {
            RollCircleIconButton(
                onClick = onLeaveSubView,
                size = if (compact) 30.dp else 34.dp,
                modifier = Modifier.semantics { contentDescription = leaveDescription }
            ) {
                RollIcons.ChevronLeft(RollPalette.Ink, size = if (compact) 16.dp else 18.dp)
            }
        }
        if (compact) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (liveActive) 6.dp else 8.dp)
            ) {
                Text("相册", color = RollPalette.Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                if (state.listing) CircularProgressIndicator(
                    Modifier.size(13.dp), strokeWidth = 1.5.dp, color = RollPalette.Accent
                )
                if (liveActive) {
                    LiveStatusPill(
                        mode = state.liveMode,
                        starting = state.liveStarting,
                        compact = true,
                        onClick = { album.liveDialogOpen = true }
                    )
                }
                Box(Modifier.size(6.dp).background(RollPalette.Ready, CircleShape))
                Text(
                    camera,
                    color = RollPalette.InkSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (state.shots.isNotEmpty()) {
                    Text(
                        "·  ${state.shots.size} 张",
                        color = RollPalette.InkSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("相册", color = RollPalette.Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    if (state.listing) CircularProgressIndicator(
                        Modifier.size(14.dp), strokeWidth = 1.6.dp, color = RollPalette.Accent
                    )
                    if (liveActive) {
                        LiveStatusPill(
                            mode = state.liveMode,
                            starting = state.liveStarting,
                            compact = false,
                            onClick = { album.liveDialogOpen = true }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(6.dp).background(RollPalette.Ready, CircleShape))
                    Text(
                        camera,
                        color = RollPalette.InkSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (state.shots.isNotEmpty()) {
                        Text(
                            "·  ${state.shots.size} 张",
                            color = RollPalette.InkSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
        if (onSearch != null && (state.shots.isNotEmpty() || filterActive)) {
            SearchButton(active = filterActive, onClick = onSearch)
        }
        if (canSelect) {
            Surface(
                onClick = onSelect, shape = CircleShape, color = RollPalette.Ink,
                contentColor = RollPalette.OnDark
            ) {
                Text(
                    "选择",
                    Modifier.padding(
                        horizontal = if (compact) 12.dp else 14.dp,
                        vertical = if (compact) 6.dp else 9.dp
                    ),
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }

    if (album.liveDialogOpen) {
        LiveImportDialog(
            state = state,
            actions = actions,
            onDismiss = { album.liveDialogOpen = false }
        )
    }
    if (album.nefDialogOpen) {
        NefBackfillDialog(
            state = state,
            actions = actions,
            onDismiss = { album.nefDialogOpen = false }
        )
    }
}

@Composable
private fun LiveStatusPill(
    mode: LiveMode,
    starting: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    val label = when {
        starting -> if (compact) "准备" else "准备中"
        mode == LiveMode.JPG -> if (compact) "边拍" else "边拍 JPG"
        mode == LiveMode.BOTH -> "JPG+NEF"
        else -> return
    }
    val desc = when {
        starting -> "边拍边传准备中，点击管理"
        mode == LiveMode.JPG -> "边拍边传 JPG 已开启，点击管理"
        else -> "边拍边传 JPG+NEF 已开启，点击管理"
    }
    val reduceMotion = LocalReduceMotion.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = RollPalette.AccentSoft,
        border = BorderStroke(0.75.dp, RollPalette.Accent.copy(alpha = 0.34f)),
        modifier = Modifier.semantics { contentDescription = desc }
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 8.dp,
                vertical = if (compact) 3.dp else 4.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (starting && !reduceMotion) {
                CircularProgressIndicator(
                    modifier = Modifier.size(9.dp),
                    strokeWidth = 1.4.dp,
                    color = RollPalette.Accent
                )
            } else {
                Box(
                    Modifier
                        .size(if (compact) 5.dp else 5.5.dp)
                        .background(RollPalette.Accent, CircleShape)
                )
            }
            Text(
                text = label,
                color = RollPalette.Accent,
                fontFamily = RollSans,
                fontSize = if (compact) 10.5.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun MenuValueRow(
    title: String,
    value: String,
    active: Boolean,
    icon: @Composable (Color) -> Unit,
    onClick: () -> Unit
) {
    val ink = if (active) RollPalette.Accent else RollPalette.Ink
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 43.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (active) RollPalette.AccentSoft else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon(ink)
        Text(
            title,
            Modifier.weight(1f),
            color = ink,
            fontFamily = RollSans,
            fontSize = 13.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            color = if (active) RollPalette.Accent else RollPalette.InkSecondary,
            fontFamily = RollSans,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
internal fun MenuToggleRow(
    title: String,
    checked: Boolean,
    icon: @Composable (Color) -> Unit,
    onToggle: (Boolean) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val trackColor = animateColorAsState(
        targetValue = if (checked) RollPalette.Accent else RollPalette.Border,
        animationSpec = if (reduceMotion) snap() else tween(150, easing = SmoothEasing),
        label = "fold track"
    )
    val knobFraction = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 1f, stiffness = 700f),
        label = "fold knob"
    )
    val travelPx = with(LocalDensity.current) { 14.dp.toPx() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 43.dp)
            .clip(RoundedCornerShape(15.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onToggle)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon(RollPalette.Ink)
        Text(
            title,
            Modifier.weight(1f),
            color = RollPalette.Ink,
            fontFamily = RollSans,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 20.dp)
                .clip(CircleShape)
                .drawBehind { drawRect(trackColor.value) }
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = knobFraction.value * travelPx }
                    .size(14.dp)
                    .background(RollPalette.Surface, CircleShape)
            )
        }
    }
}

@Composable
internal fun LiveStreamGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        val cx = size.width * 0.5f
        val cy = size.height * 0.52f
        drawCircle(color = color, radius = size.minDimension * 0.11f, center = Offset(cx, cy))
        val inner = size.minDimension * 0.25f
        val outer = size.minDimension * 0.41f
        for (r in floatArrayOf(inner, outer)) {
            val tl = Offset(cx - r, cy - r)
            val sz = Size(r * 2f, r * 2f)
            drawArc(color, startAngle = 142f, sweepAngle = 76f, useCenter = false, topLeft = tl, size = sz, style = stroke)
            drawArc(color, startAngle = -38f, sweepAngle = 76f, useCenter = false, topLeft = tl, size = sz, style = stroke)
        }
    }
}

@Composable
internal fun NefBackfillGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.55.dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val back = Path().apply {
            moveTo(w * 0.28f, h * 0.15f)
            lineTo(w * 0.78f, h * 0.15f)
            lineTo(w * 0.85f, h * 0.22f)
            lineTo(w * 0.85f, h * 0.66f)
        }
        drawPath(back, color = color.copy(alpha = 0.65f), style = stroke)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.15f, h * 0.29f),
            size = Size(w * 0.58f, h * 0.56f),
            cornerRadius = CornerRadius(2.8.dp.toPx()),
            style = stroke
        )
        val ax = w * 0.44f
        drawLine(color, Offset(ax, h * 0.42f), Offset(ax, h * 0.71f), strokeWidth = sw, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(ax - w * 0.12f, h * 0.60f)
            lineTo(ax, h * 0.72f)
            lineTo(ax + w * 0.12f, h * 0.60f)
        }
        drawPath(head, color = color, style = stroke)
    }
}

@Composable
internal fun BurstFoldGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val sw = 1.55.dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        drawLine(color.copy(alpha = 0.52f), Offset(w * 0.30f, h * 0.17f), Offset(w * 0.70f, h * 0.17f), sw, StrokeCap.Round)
        drawLine(color.copy(alpha = 0.78f), Offset(w * 0.22f, h * 0.30f), Offset(w * 0.78f, h * 0.30f), sw, StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.15f, h * 0.43f),
            size = Size(w * 0.70f, h * 0.42f),
            cornerRadius = CornerRadius(2.8.dp.toPx()),
            style = stroke
        )
    }
}

@Composable
internal fun MenuRow(
    title: String, selected: Boolean = false, enabled: Boolean = true, danger: Boolean = false,
    icon: @Composable (Color) -> Unit, onClick: () -> Unit
) {
    val ink = when {
        !enabled -> RollPalette.InkMuted.copy(alpha = 0.58f)
        selected -> RollPalette.Accent
        danger -> RollPalette.Error
        else -> RollPalette.Ink
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 43.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) RollPalette.AccentSoft else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon(ink)
        Text(
            title, Modifier.weight(1f), color = ink, fontFamily = RollSans, fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        if (selected) RollIcons.Check(ink, size = 15.dp)
    }
}

@Composable
internal fun GearGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(19.dp)) {
        val sw = size.minDimension * 0.088f
        val rInner = size.minDimension * 0.145f
        val rBody = size.minDimension * 0.305f
        val rOuter = size.minDimension * 0.435f
        val cx = center.x
        val cy = center.y
        drawCircle(color, radius = rInner, center = center, style = Stroke(width = sw))
        drawCircle(color, radius = rBody, center = center, style = Stroke(width = sw))
        for (i in 0 until 8) {
            val angle = i * (PI / 4.0)
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(cx + cosA * rBody, cy + sinA * rBody),
                end = Offset(cx + cosA * rOuter, cy + sinA * rOuter),
                strokeWidth = sw * 1.15f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun DensityGlyph(index: Int, color: Color) {
    Canvas(Modifier.size(15.dp)) {
        val count = (index + 2).coerceAtMost(4)
        val step = size.width / count
        val gap = step * 0.24f
        for (x in 0 until count) for (y in 0 until count) {
            drawRoundRect(
                color,
                Offset(x * step + gap / 2, y * step + gap / 2),
                androidx.compose.ui.geometry.Size(step - gap, step - gap),
                androidx.compose.ui.geometry.CornerRadius(step * 0.18f)
            )
        }
    }
}

@Composable
internal fun SettingsEntry(
    onClick: () -> Unit,
    size: Dp,
    enabled: Boolean = true
) {
    RollCircleIconButton(
        onClick = onClick,
        enabled = enabled,
        size = size,
        modifier = Modifier
            .semantics { contentDescription = "设置" }
    ) {
        GearGlyph(RollPalette.Ink)
    }
}

@Composable
internal fun AlbumDock(
    album: AlbumNavigation,
    shots: List<Shot>,
    onSettings: () -> Unit,
    onCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val narrow = compact || LocalConfiguration.current.screenWidthDp < 360
    val entrySize = if (narrow) 40.dp else 48.dp
    val spacing = if (narrow) 8.dp else 10.dp
    Row(
        modifier.widthIn(max = if (compact) 304.dp else 344.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsEntry(onSettings, size = entrySize)
        SlidingTabs(
            Period.entries.map { it.label }, album.period.ordinal,
            onSelect = { album.open(Period.entries[it], shots) },
            modifier = Modifier.weight(1f).albumSwipe(true, album, shots, tray = true),
            compact = narrow,
            onDoubleTapActive = { album.requestScrollToTop() }
        )
        CalendarEntry(onCalendar, size = entrySize)
    }
}
