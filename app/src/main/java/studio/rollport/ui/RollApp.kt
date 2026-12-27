package studio.rollport.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.dp
import studio.rollport.Phase
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.photoMonths
import java.time.YearMonth

private enum class Page { CONNECT, GALLERY, CALENDAR, PHOTO }

@Composable
fun RollApp(state: RollState, actions: RollActions) {
    val mediaCache = remember { RollMediaCache() }
    mediaCache.syncSession(state.session)

    var editor by remember(state.session) { mutableStateOf<FrameInput?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) editor = FrameInput.Local(uri)
    }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showLocation by rememberSaveable { mutableStateOf(false) }
    var viewerPhotoId by remember { mutableStateOf<Long?>(null) }
    var viewerOpen by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    val album = rememberAlbumNavigation(state.session)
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
            focus != null -> state.shots.filter { it.date == focus }
            selectedMonth != null -> selectedMonth.photos
            else -> state.shots
        }
    }
    val gallery = if (visible === state.shots) state else state.copy(shots = visible)

    LaunchedEffect(focus, visible.isEmpty(), state.listing, selectedMonth?.month, album.monthDetailOpen) {
        if (!state.listing && focus != null && visible.isEmpty()) album.leaveDay()
        if (!state.listing && album.monthDetailOpen && months.isEmpty()) album.leaveMonthDetail()
        if (!state.listing && selectedMonth != null && album.month != selectedMonth.month) {
            album.chooseMonth(selectedMonth.month)
        }
    }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    LaunchedEffect(album.inMonthOverview) {
        if (album.inMonthOverview && selectionMode) {
            selectionMode = false
            selectedIds = emptySet()
        }
    }

    // 切换会话或断开连接时自动复位子界面与选择态
    LaunchedEffect(state.session, state.phase) {
        if (state.phase != Phase.READY) {
            viewerOpen = false
            viewerPhotoId = null
            selectionMode = false
            selectedIds = emptySet()
        }
    }

    // 列表刷新后若正在查看的照片已不存在，安全退回相册页
    LaunchedEffect(visible, viewerPhotoId) {
        val openId = viewerPhotoId
        if (openId != null && visible.none { it.id == openId }) {
            viewerOpen = false
            viewerPhotoId = null
        }
    }

    // 系统返回键优先级：诊断弹窗 > 大图查看 > 多选退出 > 聚焦单日 > 单月详情回月份总览
    BackHandler(
        enabled = showDiagnostics || viewerOpen || selectionMode || focus != null || album.monthDetailOpen
    ) {
        when {
            showDiagnostics -> showDiagnostics = false
            viewerOpen -> viewerOpen = false
            selectionMode -> {
                selectionMode = false
                selectedIds = emptySet()
            }
            focus != null -> album.leaveDay()
            album.monthDetailOpen -> album.leaveMonthDetail()
        }
    }

    RollTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RollPalette.Paper)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
            val landscapeNoticePad = if (maxWidth > maxHeight && maxHeight < 500.dp) 58.dp else 86.dp
            val page = when {
                state.phase != Phase.READY -> Page.CONNECT
                viewerOpen -> Page.PHOTO
                album.calendarOpen -> Page.CALENDAR
                else -> Page.GALLERY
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
                targetState = page,
                transitionSpec = {
                    when {
                        targetState == Page.CALENDAR || initialState == Page.CALENDAR -> {
                            val entering = targetState == Page.CALENDAR
                            (scaleIn(tween(215), initialScale = if (entering) 0.955f else 1.035f) +
                                fadeIn(tween(155, 20))).togetherWith(fadeOut(tween(120)))
                        }
                        targetState == Page.PHOTO ->
                            (scaleIn(tween(275), initialScale = 0.67f, transformOrigin = origin) + fadeIn(tween(155)))
                                .togetherWith(fadeOut(tween(160)) + scaleOut(tween(245), targetScale = 1.04f))
                        initialState == Page.PHOTO ->
                            (fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 1.035f))
                                .togetherWith(
                                    fadeOut(tween(165)) +
                                        scaleOut(tween(205), targetScale = 0.72f, transformOrigin = origin)
                                )
                        else ->
                            (slideInVertically(tween(255)) { it / 22 } + fadeIn(tween(185, 40)))
                                .togetherWith(fadeOut(tween(135)))
                    }
                },
                label = "album navigation"
            ) { screen ->
                when (screen) {
                    Page.CONNECT -> ConnectScreen(
                        state = state, actions = actions,
                        onLocation = { showLocation = true },
                        onOpenDiagnostics = { showDiagnostics = true }
                    )
                    Page.CALENDAR -> {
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
                    Page.PHOTO -> viewerPhotoId?.let { id ->
                        PhotoViewerScreen(
                            state = gallery, actions = actions, cache = mediaCache,
                            initialPhotoId = id,
                            onCurrentPhotoChanged = { viewerPhotoId = it },
                            onFrame = { shot, preview, format ->
                                editor = FrameInput.Camera(listOf(shot), format, preview)
                            },
                            onBack = { viewerOpen = false }
                        )
                    }
                    Page.GALLERY -> if (state.phase == Phase.READY) GalleryScreen(
                        album = album, months = months, onLocation = { showLocation = true },
                        onLocalFrame = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                        onFrame = { photos, format ->
                            editor = FrameInput.Camera(
                                photos, format, mediaCache.getPreview(state.session, photos.first())
                            )
                        },
                        state = gallery,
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
                        onOpenPhoto = { id, pivot ->
                            origin = pivot
                            viewerPhotoId = id
                            viewerOpen = true
                        },
                        onOpenDiagnostics = { showDiagnostics = true }
                    )
                }
            }

            if (page == Page.GALLERY) {
                SaveNotice(state.message, Modifier.align(Alignment.BottomCenter).padding(bottom = landscapeNoticePad))
            }
            AnimatedContent(
                targetState = editor,
                transitionSpec = {
                    (fadeIn(tween(170)) + slideInVertically(tween(255)) { it / 10 })
                        .togetherWith(fadeOut(tween(160)))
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
