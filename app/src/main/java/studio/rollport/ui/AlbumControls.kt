package studio.rollport.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import studio.rollport.DownloadFormat
import studio.rollport.RollState
import studio.rollport.Shot
import studio.rollport.gridDensities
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

@Stable
internal class AlbumNavigation(context: Context? = null) {
    private val prefs = context?.applicationContext?.getSharedPreferences(ALBUM_PREFS, Context.MODE_PRIVATE)

    var period by mutableStateOf(Period.DAY)
    var layout by mutableStateOf(loadLayout())
        private set
    var density by mutableFloatStateOf(loadDensity())
        private set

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
internal fun rememberAlbumNavigation(session: Int): AlbumNavigation {
    val context = LocalContext.current
    return remember(session, context) { AlbumNavigation(context) }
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
        if (reduceMotion) tween(0) else spring(0.82f, 500f),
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
                    .offset { IntOffset((cell.toPx() * position.value).roundToInt(), 0) }
                    .width(cell)
                    .height(height)
                    .background(RollPalette.AccentSoft, CircleShape)
            )
            Row {
                labels.forEachIndexed { i, text ->
                    val color by animateColorAsState(
                        if (i != active) RollPalette.InkSecondary else RollPalette.Accent,
                        tween(175), label = "tab label"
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
    onSelect: () -> Unit,
    album: AlbumNavigation,
    onLeaveSubView: (() -> Unit)?,
    onRefresh: () -> Unit,
    onDiagnostics: () -> Unit,
    onLocation: () -> Unit,
    onLocalFrame: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    leaveDescription: String = "返回相册",
    compact: Boolean = false
) {
    var settingsOpen by remember { mutableStateOf(false) }
    val canSelect = state.shots.isNotEmpty() && !album.inMonthOverview
    val camera = state.camera.substringBefore(" · ")

    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 9.dp)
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("相册", color = RollPalette.Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (state.listing) CircularProgressIndicator(
                    Modifier.size(13.dp), strokeWidth = 1.5.dp, color = RollPalette.Accent
                )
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
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("相册", color = RollPalette.Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    if (state.listing) CircularProgressIndicator(
                        Modifier.size(14.dp), strokeWidth = 1.6.dp, color = RollPalette.Accent
                    )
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
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
        if (canSelect) {
            Surface(
                onClick = onSelect, shape = CircleShape, color = RollPalette.Ink,
                contentColor = RollPalette.OnDark
            ) {
                Text(
                    "选择",
                    Modifier.padding(
                        horizontal = if (compact) 14.dp else 17.dp,
                        vertical = if (compact) 6.dp else 9.dp
                    ),
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Box {
            RollCircleIconButton(
                onClick = { settingsOpen = true },
                size = if (compact) 34.dp else 38.dp,
                modifier = Modifier.semantics { contentDescription = "相册设置" }
            ) {
                GearGlyph(RollPalette.Ink)
            }
            if (settingsOpen) {
                AlbumSettingsPopup(
                    state = state,
                    album = album,
                    dismiss = { settingsOpen = false },
                    onRefresh = { settingsOpen = false; onRefresh() },
                    onLocation = { settingsOpen = false; onLocation() },
                    onLocalFrame = { settingsOpen = false; onLocalFrame() },
                    onDiagnostics = { settingsOpen = false; onDiagnostics() },
                    onDisconnect = { settingsOpen = false; onDisconnect() }
                )
            }
        }
    }
}

@Composable
private fun AlbumSettingsPopup(
    state: RollState,
    album: AlbumNavigation,
    dismiss: () -> Unit,
    onRefresh: () -> Unit,
    onLocation: () -> Unit,
    onLocalFrame: () -> Unit,
    onDiagnostics: () -> Unit,
    onDisconnect: () -> Unit
) {
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    val maxPopupH = (screenH - 64.dp).coerceIn(180.dp, 460.dp)
    val offset = with(LocalDensity.current) { (if (screenH < 500.dp) 36.dp else 42.dp).roundToPx() }
    val presets = listOf("大图", "标准", "紧凑", "一览")
    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(0, offset),
        properties = PopupProperties(focusable = true),
        onDismissRequest = dismiss
    ) {
        val arrival = remember { Animatable(0f) }
        LaunchedEffect(Unit) { arrival.animateTo(1f, spring(0.82f, 680f)) }
        Box(Modifier.padding(9.dp)) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = RollPalette.Surface,
                border = BorderStroke(0.75.dp, RollPalette.Border),
                shadowElevation = 10.dp,
                modifier = Modifier.graphicsLayer {
                    transformOrigin = TransformOrigin(0.92f, 0f)
                    alpha = arrival.value.coerceIn(0f, 1f)
                    scaleX = 0.89f + arrival.value * 0.11f
                    scaleY = scaleX
                }
            ) {
                Column(
                    Modifier
                        .width(238.dp)
                        .heightIn(max = maxPopupH)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SlidingTabs(
                        labels = AlbumLayout.entries.map { it.label },
                        active = album.layout.ordinal,
                        onSelect = { album.setLayoutMode(AlbumLayout.entries[it]) },
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        presets.forEachIndexed { idx, title ->
                            val targetCols = gridDensities[idx]
                            val active = abs(album.density - targetCols.toFloat()) < 0.18f
                            val touch = remember { MutableInteractionSource() }
                            val fill by animateColorAsState(
                                if (active) RollPalette.AccentSoft else RollPalette.Paper,
                                tween(140), label = "density preset"
                            )
                            val tint by animateColorAsState(
                                if (active) RollPalette.Accent else RollPalette.InkSecondary,
                                tween(140), label = "density tint"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .pressFeedback(touch)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(fill)
                                    .selectable(
                                        selected = active,
                                        interactionSource = touch,
                                        indication = null,
                                        role = Role.RadioButton
                                    ) {
                                        album.resize(targetCols)
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                DensityGlyph(idx, tint)
                                Text(
                                    text = title,
                                    color = tint,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .height(0.75.dp)
                            .background(RollPalette.Border)
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        MenuRow(
                            "刷新相册",
                            enabled = !state.listing && state.progress == null,
                            icon = { RollIcons.Refresh(it, size = 18.dp) },
                            onClick = onRefresh
                        )
                        MenuRow(
                            "保存位置",
                            enabled = state.progress == null,
                            icon = { FolderGlyph(it) },
                            onClick = onLocation
                        )
                        MenuRow(
                            "本地照片加水印",
                            enabled = state.progress == null,
                            icon = { RollIcons.SelectGrid(it, size = 18.dp) },
                            onClick = onLocalFrame
                        )
                        MenuRow(
                            "连接日志",
                            icon = { RollIcons.Terminal(it, size = 18.dp) },
                            onClick = onDiagnostics
                        )
                        MenuRow(
                            "断开相机",
                            enabled = state.progress == null,
                            danger = true,
                            icon = { RollIcons.Disconnect(it, size = 18.dp) },
                            onClick = onDisconnect
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AlbumMenu(above: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val offset = with(LocalDensity.current) { (if (above) (-48).dp else 40.dp).roundToPx() }
    Popup(
        alignment = if (above) Alignment.BottomEnd else Alignment.TopEnd,
        offset = IntOffset(0, offset),
        properties = PopupProperties(focusable = true),
        onDismissRequest = dismiss
    ) {
        val arrival = remember { Animatable(0f) }
        LaunchedEffect(Unit) { arrival.animateTo(1f, spring(0.82f, 700f)) }
        Box(Modifier.padding(9.dp)) {
            Surface(
                shape = RoundedCornerShape(23.dp), color = RollPalette.Surface,
                border = BorderStroke(0.75.dp, RollPalette.Border), shadowElevation = 9.dp,
                modifier = Modifier.graphicsLayer {
                    transformOrigin = TransformOrigin(0.9f, if (above) 1f else 0f)
                    alpha = arrival.value.coerceIn(0f, 1f)
                    scaleX = 0.88f + arrival.value * 0.12f
                    scaleY = scaleX
                }
            ) {
                Column(Modifier.width(166.dp).padding(6.dp), content = content)
            }
        }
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
private fun GearGlyph(color: Color, modifier: Modifier = Modifier) {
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
private fun DensityGlyph(index: Int, color: Color) {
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
internal fun AlbumDock(
    album: AlbumNavigation,
    shots: List<Shot>,
    onCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier.widthIn(max = if (compact) 264.dp else 296.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SlidingTabs(
            Period.entries.map { it.label }, album.period.ordinal,
            onSelect = { album.open(Period.entries[it], shots) },
            modifier = Modifier.weight(1f).albumSwipe(true, album, shots, tray = true),
            compact = compact,
            onDoubleTapActive = { album.requestScrollToTop() }
        )
        CalendarEntry(onCalendar, size = if (compact) 40.dp else 48.dp)
    }
}
