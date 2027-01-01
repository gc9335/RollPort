package studio.rollport.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.rollport.AlbumFilter
import studio.rollport.BurstView
import studio.rollport.Phase
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.SaveFilter
import studio.rollport.Shot
import studio.rollport.photoDays
import studio.rollport.shotsOnDate
import studio.rollport.visibleBurstGroups
import studio.rollport.photoMonths
import java.time.YearMonth

private enum class Page { CONNECT, GALLERY, CALENDAR, PHOTO, SETTINGS }
private enum class BasePage { CONNECT, GALLERY, CALENDAR, SETTINGS }

private const val FILTER_THROTTLE_MS = 120L

private class FilterInput(
    val shots: List<Shot>,
    val saved: Set<Long>
) {
    override fun equals(other: Any?): Boolean =
        other is FilterInput && shots === other.shots && saved === other.saved

    override fun hashCode(): Int =
        System.identityHashCode(shots) * 31 + System.identityHashCode(saved)
}

private class FilterResult(
    val filter: AlbumFilter,
    val shots: List<Shot>,
    val inputShots: List<Shot>,
    val inputSaved: Set<Long>
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun RollApp(source: RollState, actions: RollActions) {
    val mediaCache = remember { RollMediaCache() }
    mediaCache.syncSession(source.session)

    var editor by remember(source.session) { mutableStateOf<FrameInput?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) editor = FrameInput.Local(uri)
    }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showLocation by rememberSaveable { mutableStateOf(false) }
    val connectForm = rememberSaveableStateHolder()
    var showSettings by rememberSaveable(source.session) { mutableStateOf(false) }
    var showSearch by remember(source.session) { mutableStateOf(false) }
    var filter by remember(source.session) { mutableStateOf(AlbumFilter()) }
    var selectionMode by remember(source.session) { mutableStateOf(false) }
    var selectedIds by remember(source.session) { mutableStateOf<Set<Long>>(emptySet()) }
    var viewerPhotoId by remember { mutableStateOf<Long?>(null) }
    var viewerOpen by remember { mutableStateOf(false) }
    var viewerMounted by remember { mutableStateOf(false) }
    val latestSource by rememberUpdatedState(source)
    var filterResult by remember(source.session) { mutableStateOf<FilterResult?>(null) }
    val freezeFilter = viewerMounted || viewerOpen || editor != null || selectionMode

    LaunchedEffect(source.session, filter, freezeFilter) {
        if (!filter.active) {
            if (filterResult != null) filterResult = null
            return@LaunchedEffect
        }
        if (freezeFilter) {
            val current = filterResult
            if (current == null || current.filter != filter) {
                val s = latestSource
                val saved = if (filter.status == SaveFilter.ANY) emptySet() else s.saved
                val matched = withContext(Dispatchers.Default) {
                    filter.apply(s.shots, saved)
                }
                filterResult = FilterResult(filter, matched, s.shots, saved)
            }
            return@LaunchedEffect
        }
        var lastApplyNanos = 0L
        snapshotFlow {
            val s = latestSource
            FilterInput(
                shots = s.shots,
                saved = if (filter.status == SaveFilter.ANY) emptySet() else s.saved
            )
        }
            .conflate()
            .collect { input ->
                val current = filterResult
                if (current != null &&
                    current.filter == filter &&
                    current.inputShots === input.shots &&
                    current.inputSaved === input.saved
                ) {
                    return@collect
                }
                if (lastApplyNanos != 0L) {
                    val elapsedMs = (System.nanoTime() - lastApplyNanos) / 1_000_000L
                    val remainingMs = FILTER_THROTTLE_MS - elapsedMs
                    if (remainingMs > 0L) delay(remainingMs)
                }
                val s = latestSource
                val shots = s.shots
                val saved = if (filter.status == SaveFilter.ANY) emptySet() else s.saved
                val fresh = filterResult
                if (fresh != null &&
                    fresh.filter == filter &&
                    fresh.inputShots === shots &&
                    fresh.inputSaved === saved
                ) {
                    return@collect
                }
                val prevShots = fresh?.takeIf { it.filter == filter }?.shots
                val matched = withContext(Dispatchers.Default) {
                    val result = filter.apply(shots, saved)
                    if (prevShots != null && result == prevShots) prevShots else result
                }
                filterResult = FilterResult(filter, matched, shots, saved)
                lastApplyNanos = System.nanoTime()
            }
    }

    val currentFilterResult = if (filter.active) filterResult?.takeIf { it.filter == filter } else null
    val filterPending = filter.active && currentFilterResult == null
    val filteredShots = if (!filter.active) source.shots else currentFilterResult?.shots.orEmpty()
    val state = if (!filter.active) source else source.copy(shots = filteredShots)
    var viewerSession by remember { mutableIntStateOf(0) }
    var viewerSourceRect by remember { mutableStateOf<Rect?>(null) }
    val viewerProgress = remember { Animatable(0f) }
    val viewerCoversGallery by remember {
        derivedStateOf { viewerMounted && viewerProgress.value >= 0.999f }
    }
    val viewerScope = rememberCoroutineScope()
    var viewerTransitionJob by remember { mutableStateOf<Job?>(null) }
    val reduceMotion = rememberReduceMotion() || actions.preferences.reduceMotion
    val latestReduceMotion by rememberUpdatedState(reduceMotion)
    val album = rememberAlbumNavigation(state.session, actions.preferences.startTab)
    var calendarMonth by remember(state.session) { mutableStateOf<YearMonth?>(null) }

    val focus = album.focusedDay
    val monthly = album.period == Period.MONTH
    val months = remember(state.shots, monthly) { if (monthly) photoMonths(state.shots) else emptyList() }
    val selectedMonth = if (monthly && album.monthDetailOpen) {
        months.find { it.month == album.month } ?: months.firstOrNull()
    } else {
        null
    }
    val visible = remember(state.shots, focus, selectedMonth) {
        when {
            focus != null -> shotsOnDate(state.shots, focus)
            selectedMonth != null -> selectedMonth.photos
            else -> state.shots
        }
    }
    val gallery = if (visible === state.shots) state else state.copy(shots = visible)
    // 大图完全遮挡相册时，避免底层同步运行第二条进度条/加载动画及高频字节重组
    val galleryForUnderlay = if (viewerCoversGallery && (gallery.progress != null || gallery.message.isNotEmpty() || gallery.listing)) {
        gallery.copy(progress = null, message = "", listing = false)
    } else {
        gallery
    }
    val burstFolding = state.phase == Phase.READY && album.foldBursts && !state.listing && !album.inMonthOverview
    val activeGroups = remember(state.session, burstFolding, source.shots, visible, source.catalogueBursts) {
        if (!burstFolding || visible.size < 2 || source.catalogueBursts.isEmpty()) {
            emptyMap()
        } else {
            visibleBurstGroups(source.shots, visible, source.catalogueBursts)
        }
    }
    val effectiveExpanded = remember(activeGroups, album.expandedBursts, selectionMode, selectedIds) {
        if (activeGroups.isEmpty()) {
            emptySet()
        } else if (!selectionMode || selectedIds.isEmpty()) {
            album.expandedBursts
        } else {
            var extra: MutableSet<Long>? = null
            for ((groupId, members) in activeGroups) {
                if (groupId in album.expandedBursts) continue
                var hasSelected = false
                var hasUnselected = false
                for (shot in members) {
                    if (shot.id in selectedIds) hasSelected = true else hasUnselected = true
                    if (hasSelected && hasUnselected) {
                        if (extra == null) extra = album.expandedBursts.toMutableSet()
                        extra.add(groupId)
                        break
                    }
                }
            }
            extra ?: album.expandedBursts
        }
    }
    val bursts = remember(visible, activeGroups, effectiveExpanded) {
        BurstView(visible, activeGroups, effectiveExpanded)
    }
    val latestBursts by rememberUpdatedState(bursts)

    LaunchedEffect(focus, visible.isEmpty(), state.listing, filterPending, selectedMonth?.month, album.monthDetailOpen) {
        if (!state.listing && !filterPending && focus != null && visible.isEmpty()) album.leaveDay()
        if (!state.listing && !filterPending && album.monthDetailOpen && months.isEmpty()) album.leaveMonthDetail()
        if (!state.listing && !filterPending && selectedMonth != null && album.month != selectedMonth.month) {
            album.chooseMonth(selectedMonth.month)
        }
    }

    LaunchedEffect(album.inMonthOverview) {
        if (album.inMonthOverview && selectionMode) {
            selectionMode = false
            selectedIds = emptySet()
        }
    }

    fun openViewer(id: Long) {
        viewerTransitionJob?.cancel()
        val switchingPhoto = !viewerMounted || viewerPhotoId != id
        if (switchingPhoto) {
            viewerSession++
        }
        viewerPhotoId = id
        viewerSourceRect = album.findTileBoundsInRoot(bursts.tileId(id))
        viewerOpen = true
        viewerMounted = true
        viewerTransitionJob = viewerScope.launch {
            if (switchingPhoto) {
                viewerProgress.snapTo(0f)
            }
            if (latestReduceMotion) {
                viewerProgress.snapTo(1f)
            } else {
                viewerProgress.animateTo(1f, tween(255, easing = FastOutSlowInEasing))
            }
        }
    }

    fun closeViewer() {
        if (!viewerOpen && !viewerMounted) return
        viewerTransitionJob?.cancel()
        viewerOpen = false
        val targetId = viewerPhotoId
        viewerTransitionJob = viewerScope.launch {
            if (targetId != null && !album.inMonthOverview) {
                val currentBursts = latestBursts
                val tileId = currentBursts.tileId(targetId)
                var rect = album.findTileBoundsInRoot(tileId)
                val viewportH = album.grid.layoutInfo.viewportSize.height.toFloat()
                val obscured = rect != null && viewportH > 0f && (
                    rect.center.y < album.gridRootTopPx ||
                        rect.center.y > album.gridRootTopPx + viewportH - 48f
                    )
                if (rect == null || obscured) {
                    // AlbumTimeline 在 Period.DAY（含日历聚焦单日）下均渲染 DayHeading
                    val grouped = album.period == Period.DAY
                    val targetIndex = resolveGridItemIndex(currentBursts.tiles, grouped, tileId)
                    if (targetIndex >= 0) {
                        album.grid.scrollToItem(targetIndex, 0)
                        withFrameNanos { }
                        val liveViewportH = album.grid.layoutInfo.viewportSize.height.toFloat()
                        if (targetIndex > 0 && liveViewportH > 0f) {
                            album.grid.scrollBy(-liveViewportH * 0.30f)
                            withFrameNanos { }
                        }
                        rect = album.findTileBoundsInRoot(tileId)
                    }
                }
                viewerSourceRect = rect
            } else {
                viewerSourceRect = null
            }
            if (latestReduceMotion) {
                viewerProgress.snapTo(0f)
            } else {
                viewerProgress.animateTo(0f, tween(225, easing = FastOutSlowInEasing))
            }
            if (!viewerOpen) {
                viewerMounted = false
                viewerSourceRect = null
            }
        }
    }

    // 切换会话或断开连接时自动复位子界面与选择态
    LaunchedEffect(state.session, state.phase, album.calendarOpen) {
        if (state.phase != Phase.READY || album.calendarOpen) {
            viewerTransitionJob?.cancel()
            viewerOpen = false
            viewerMounted = false
            viewerSourceRect = null
            viewerProgress.snapTo(0f)
            if (state.phase != Phase.READY) {
                viewerPhotoId = null
                selectionMode = false
                selectedIds = emptySet()
            }
        }
    }

    // 列表刷新后若正在查看的照片已不存在，安全退回相册页
    LaunchedEffect(visible, viewerPhotoId) {
        val openId = viewerPhotoId
        if (openId != null && visible.none { it.id == openId }) {
            viewerTransitionJob?.cancel()
            viewerOpen = false
            viewerMounted = false
            viewerPhotoId = null
            viewerSourceRect = null
            viewerProgress.snapTo(0f)
        }
    }

    fun applyFilter(next: AlbumFilter) {
        showSearch = false
        filter = next
        if (selectionMode) {
            selectionMode = false
            selectedIds = emptySet()
        }
        if (album.focusedDay != null) album.leaveDay()
        if (album.monthDetailOpen) album.leaveMonthDetail()
        album.requestScrollToTop()
    }

    val canClearFilterOnBack = filter.active && source.phase == Phase.READY && !album.calendarOpen
    // 系统返回键优先级：搜索/诊断弹窗 > 设置 > 大图查看 > 多选退出 > 聚焦单日 > 单月详情回月份总览 > 清除筛选
    BackHandler(
        enabled = showSearch || showDiagnostics || showSettings || viewerOpen || selectionMode || focus != null || album.monthDetailOpen || canClearFilterOnBack
    ) {
        when {
            showSearch -> showSearch = false
            showDiagnostics -> showDiagnostics = false
            showSettings -> showSettings = false
            viewerOpen -> closeViewer()
            selectionMode -> {
                selectionMode = false
                selectedIds = emptySet()
            }
            focus != null -> album.leaveDay()
            album.monthDetailOpen -> album.leaveMonthDetail()
            canClearFilterOnBack -> applyFilter(AlbumFilter())
        }
    }

    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
    RollTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RollPalette.Paper)
        ) {
            if (showSearch && source.phase == Phase.READY) {
                Box(Modifier.zIndex(10f)) {
                    AlbumSearchDialog(
                        initial = filter,
                        shots = source.shots,
                        saved = source.saved,
                        onApply = ::applyFilter,
                        onDismiss = { showSearch = false }
                    )
                }
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
            val landscapeNoticePad = if (maxWidth > maxHeight && maxHeight < 500.dp) 58.dp else 86.dp
            val page = when {
                showSettings -> Page.SETTINGS
                state.phase != Phase.READY -> Page.CONNECT
                viewerOpen -> Page.PHOTO
                album.calendarOpen -> Page.CALENDAR
                else -> Page.GALLERY
            }
            val basePage = when {
                showSettings -> BasePage.SETTINGS
                state.phase != Phase.READY -> BasePage.CONNECT
                album.calendarOpen -> BasePage.CALENDAR
                else -> BasePage.GALLERY
            }
            LaunchedEffect(state.session, page, editor == null) {
                snapshotFlow {
                    val browsing = (page == Page.GALLERY || page == Page.CALENDAR) && editor == null
                    val scrolling = page == Page.GALLERY && (album.grid.isScrollInProgress || album.pinching)
                    Triple(
                        browsing,
                        scrolling,
                        when {
                            page == Page.CALENDAR -> calendarMonth
                            page == Page.GALLERY && album.period == Period.MONTH && album.monthDetailOpen -> album.month
                            else -> null
                        }
                    )
                }.collect { (visiblePage, moving, displayed) ->
                    actions.browse(visiblePage, moving, displayed)
                }
            }
            AnimatedContent(
                targetState = basePage,
                modifier = if (basePage == BasePage.GALLERY && viewerMounted) {
                    Modifier.clearAndSetSemantics { invisibleToUser() }
                } else {
                    Modifier
                },
                transitionSpec = {
                    val targetDepth = when (targetState) {
                        BasePage.CONNECT -> 0
                        BasePage.GALLERY -> 1
                        BasePage.CALENDAR -> 2
                        BasePage.SETTINGS -> 3
                    }
                    val initialDepth = when (initialState) {
                        BasePage.CONNECT -> 0
                        BasePage.GALLERY -> 1
                        BasePage.CALENDAR -> 2
                        BasePage.SETTINGS -> 3
                    }
                    val transform = when {
                        reduceMotion -> EnterTransition.None.togetherWith(ExitTransition.None)
                        targetState == BasePage.SETTINGS -> {
                            slideInHorizontally(tween(225, easing = SmoothEasing)) { it }
                                .togetherWith(
                                    slideOutHorizontally(tween(225, easing = SmoothEasing)) { -(it / 8) }
                                )
                        }
                        initialState == BasePage.SETTINGS -> {
                            slideInHorizontally(tween(195, easing = SmoothEasing)) { -(it / 8) }
                                .togetherWith(
                                    slideOutHorizontally(tween(195, easing = SmoothEasing)) { it }
                                )
                        }
                        targetState == BasePage.CALENDAR -> {
                            (slideInVertically(tween(185, easing = SmoothEasing)) { it / 10 } +
                                fadeIn(tween(90, easing = FastOutSlowInEasing)))
                                .togetherWith(
                                    slideOutVertically(tween(185, easing = SmoothEasing)) { -(it / 54) }
                                )
                        }
                        initialState == BasePage.CALENDAR -> {
                            slideInVertically(tween(160, easing = SmoothEasing)) { -(it / 54) }
                                .togetherWith(
                                    slideOutVertically(tween(160, easing = SmoothEasing)) { it / 12 } +
                                        fadeOut(tween(115, easing = FastOutSlowInEasing))
                                )
                        }
                        targetDepth > initialDepth -> {
                            (slideInVertically(tween(195, easing = SmoothEasing)) { it / 24 } +
                                fadeIn(tween(135, easing = FastOutSlowInEasing)))
                                .togetherWith(
                                    slideOutVertically(tween(195, easing = SmoothEasing)) { -(it / 64) } +
                                        fadeOut(tween(120, easing = FastOutSlowInEasing))
                                )
                        }
                        else -> {
                            slideInVertically(tween(185, easing = SmoothEasing)) { -(it / 64) }
                                .togetherWith(
                                    slideOutVertically(tween(185, easing = SmoothEasing)) { it / 24 } +
                                        fadeOut(tween(125, easing = FastOutSlowInEasing))
                                )
                        }
                    }
                    transform.using(null).apply { targetContentZIndex = targetDepth.toFloat() }
                },
                label = "album navigation"
            ) { screen ->
                when (screen) {
                    BasePage.CONNECT -> connectForm.SaveableStateProvider(state.wifiMode.name) {
                        ConnectScreen(
                            state = state, actions = actions,
                            onSettings = { showSettings = true }
                        )
                    }
                    BasePage.SETTINGS -> RollSettingsScreen(
                        state = source,
                        actions = actions,
                        album = album,
                        onBack = { showSettings = false },
                        onLocation = { showLocation = true },
                        onLocalFrame = {
                            showSettings = false
                            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                        },
                        onDiagnostics = { showDiagnostics = true }
                    )
                    BasePage.CALENDAR -> {
                        val covers by actions.dayCovers.collectAsState()
                        AlbumCalendar(
                            state, mediaCache, actions, album.calendarStart, album::focus,
                            onBack = { album.calendarOpen = false }, covers = covers,
                            onMonth = { calendarMonth = it },
                            onSelectDay = { date ->
                                val ids = state.shots.filter { it.date == date }.mapTo(linkedSetOf()) { it.id }
                                if (ids.isNotEmpty()) {
                                    album.focus(date)
                                    selectedIds = ids
                                    selectionMode = true
                                }
                            },
                            layout = album.layout
                        )
                    }
                    BasePage.GALLERY -> if (state.phase == Phase.READY) GalleryScreen(
                        album = album, months = months,
                        filter = filter,
                        filteredCount = state.shots.size,
                        filterPending = filterPending,
                        onOpenSearch = { showSearch = true },
                        onClearFilter = { applyFilter(AlbumFilter()) },
                        onFrame = { photos, format ->
                            editor = FrameInput.Camera(
                                photos, format, mediaCache.getPreview(state.session, photos.first())
                            )
                        },
                        state = galleryForUnderlay,
                        bursts = bursts,
                        actions = actions,
                        cache = mediaCache,
                        selectionMode = selectionMode,
                        selectedIds = selectedIds,
                        onEnterSelection = { initialId ->
                            selectionMode = true
                            selectedIds = if (initialId != null) setOf(initialId) else emptySet()
                        },
                        onExitSelection = {
                            selectionMode = false
                            selectedIds = emptySet()
                        },
                        onSelectionChange = { selectionMode = true; selectedIds = it },
                        onToggleSelect = { id ->
                            selectedIds = if (id in selectedIds) {
                                selectedIds - id
                            } else {
                                selectedIds + id
                            }
                        },
                        onToggleSection = { section ->
                            selectionMode = true
                            selectedIds = if (selectedIds.containsAll(section)) selectedIds - section
                            else selectedIds + section
                        },
                        onToggleSelectAll = {
                            val allIds = visible.map { it.id }.toSet()
                            selectedIds = if (allIds.isNotEmpty() && selectedIds.containsAll(allIds)) {
                                emptySet()
                            } else {
                                allIds
                            }
                        },
                        onOpenPhoto = { id, _ ->
                            openViewer(id)
                        },
                        onSettings = { showSettings = true },
                        modifier = Modifier
                            .drawWithContent {
                                // 大图完全盖住后直接跳过底层相册绘制，保留布局与返回定位且无离屏半透明合成
                                if (viewerProgress.value < 0.999f) drawContent()
                            }
                            .graphicsLayer {
                                val p = viewerProgress.value
                                if (p > 0.001f && p < 0.999f && !reduceMotion) {
                                    val s = 1f - 0.024f * p
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                    )
                }
            }

            if (basePage == BasePage.GALLERY && viewerMounted) {
                viewerPhotoId?.let { id ->
                    key(viewerSession) {
                        PhotoViewerScreen(
                            state = gallery,
                            actions = actions,
                            cache = mediaCache,
                            initialPhotoId = id,
                            onCurrentPhotoChanged = { if (viewerOpen) viewerPhotoId = it },
                            onFrame = { shot, preview, format ->
                                editor = FrameInput.Camera(listOf(shot), format, preview)
                            },
                            onBack = { closeViewer() },
                            interactive = viewerOpen,
                            transitionProgress = { viewerProgress.value },
                            sourceRectInRoot = { viewerSourceRect },
                            sourceCornerDp = { album.lastTileCornerDp },
                            preferMissing = filter.status == SaveFilter.PARTIAL
                        )
                    }
                }
            }

            if (page == Page.GALLERY && !viewerMounted) {
                SaveNotice(state.message, Modifier.align(Alignment.BottomCenter).padding(bottom = landscapeNoticePad))
            }
            AnimatedContent(
                targetState = editor,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(tween(0)).togetherWith(fadeOut(tween(0)))
                    } else {
                        (fadeIn(tween(170)) + slideInVertically(tween(255)) { it / 10 })
                            .togetherWith(fadeOut(tween(160)))
                    }
                }, modifier = Modifier.fillMaxSize(), label = "frame editor"
            ) { input ->
                if (input != null) FrameEditor(input, actions, onBack = { editor = null })
            }
            if (showLocation) SaveLocation(actions::folderChanged) { showLocation = false }
            state.pairing?.let { PairCamera(it, actions::pair) }
            if (showDiagnostics) {
                RollDiagnosticsDialog(
                    state = state,
                    readCacheSize = actions::cacheSize,
                    onDismiss = { showDiagnostics = false }
                )
            }
            }
        }
    }
    }
}

private fun resolveGridItemIndex(shots: List<Shot>, grouped: Boolean, shotId: Long): Int {
    if (!grouped) return shots.indexOfFirst { it.id == shotId }
    val days = photoDays(shots, headings = true)
    for (day in days) {
        val local = day.shots.indexOfFirst { it.id == shotId }
        if (local >= 0) return day.index + 1 + local
    }
    return -1
}
