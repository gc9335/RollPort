package studio.rollport.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.rollport.AlbumFilter
import studio.rollport.DownloadFormat
import studio.rollport.PhotoMonth
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.Shot
import studio.rollport.downloadQueue

@Composable
internal fun GalleryScreen(
    state: RollState,
    actions: RollActions,
    cache: RollMediaCache,
    album: AlbumNavigation,
    months: List<PhotoMonth>,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onEnterSelection: (Long?) -> Unit,
    onExitSelection: () -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectionChange: (Set<Long>) -> Unit,
    onToggleSection: (Set<Long>) -> Unit,
    onToggleSelectAll: () -> Unit,
    onOpenPhoto: (Long, TransformOrigin) -> Unit,
    onSettings: () -> Unit,
    onFrame: (List<Shot>, DownloadFormat) -> Unit,
    bursts: studio.rollport.BurstView,
    modifier: Modifier = Modifier,
    filter: AlbumFilter = AlbumFilter(),
    filteredCount: Int = state.shots.size,
    filterPending: Boolean = false,
    onOpenSearch: () -> Unit = {},
    onClearFilter: () -> Unit = {}
) {
    val reduceMotion = LocalReduceMotion.current
    val activeBursts = if (bursts.groups.isNotEmpty()) bursts else null
    val toggleBurst: (Long) -> Unit = remember(album) { { id: Long -> album.toggleBurst(id) } }
    val timelineState = remember(state.session, bursts.tiles, state.saved) {
        RollState(shots = bursts.tiles, saved = state.saved, session = state.session)
    }
    val tileSelectedIds = remember(activeBursts, selectedIds) {
        if (activeBursts == null || selectedIds.isEmpty()) selectedIds else activeBursts.tileSelection(selectedIds)
    }
    val chosen = remember(state.shots, selectedIds) {
        if (selectedIds.isEmpty()) emptyList() else state.shots.filter { it.id in selectedIds }
    }
    val leaveSubView: (() -> Unit)? = when {
        album.focusedDay != null -> album::leaveDay
        album.monthDetailOpen -> album::leaveMonthDetail
        else -> null
    }
    val leaveLabel = if (album.monthDetailOpen && album.focusedDay == null) "返回月份总览" else "返回相册"

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(RollPalette.Paper)
            .albumSwipe(!selectionMode && state.shots.isNotEmpty() && !album.monthDetailOpen, album, state.shots)
    ) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        val headerVPad = if (isLandscape) 4.dp else 12.dp
        val bottomHPadding = if (isLandscape) 12.dp else 16.dp
        val toolsMaxWidth = (maxWidth - bottomHPadding * 2).coerceAtLeast(0.dp)
        val density = LocalDensity.current
        var headerHeightPx by remember(isLandscape) { mutableIntStateOf(0) }

        Column(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = selectionMode,
                transitionSpec = {
                    val transition = if (reduceMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val dir = if (targetState) -1 else 1
                        (slideInVertically(tween(180)) { dir * (it / 6) } + fadeIn(tween(150, 20)))
                            .togetherWith(fadeOut(tween(110)))
                    }
                    transition.using(null)
                },
                label = "selection toolbar"
            ) { selecting ->
                if (selecting) {
                    val minHeight = with(density) { headerHeightPx.toDp() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = minHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        SelectionTopBar(
                            selectedCount = chosen.size,
                            allSelected = state.shots.isNotEmpty() && chosen.size == state.shots.size,
                            hasPhotos = state.shots.isNotEmpty(),
                            onCancel = onExitSelection,
                            onToggleSelectAll = onToggleSelectAll,
                            modifier = Modifier.padding(horizontal = 17.dp, vertical = headerVPad),
                            compact = isLandscape
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                if (size.height > 0 && size.height != headerHeightPx) {
                                    headerHeightPx = size.height
                                }
                            }
                    ) {
                        AlbumHeader(
                            state = state,
                            actions = actions,
                            onSelect = { onEnterSelection(null) },
                            album = album,
                            onLeaveSubView = leaveSubView,
                            leaveDescription = leaveLabel,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = headerVPad),
                            compact = isLandscape,
                            filterActive = filter.active,
                            onSearch = onOpenSearch
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = filter.active,
                enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(150)) + expandVertically(tween(180)),
                exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(tween(150))
            ) {
                FilterSummary(
                    filter = filter,
                    count = filteredCount,
                    onEdit = onOpenSearch,
                    onClear = onClearFilter
                )
            }
            RollFeedback(
                progress = state.progress,
                message = if (state.shots.isEmpty() && !filter.active) "" else state.message,
                onCancel = actions::cancel,
                retryCount = state.retryCount,
                onRetry = actions::retryTransfer,
                onDismissRetry = actions::discardRetry,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            when {
                state.shots.isNotEmpty() -> CompositionLocalProvider(
                    LocalBurstView provides activeBursts,
                    LocalBurstToggle provides toggleBurst
                ) {
                    AlbumTimeline(
                        state = timelineState,
                        actions = actions,
                        cache = cache,
                        album = album,
                        months = months,
                        selectionMode = selectionMode,
                        selectedIds = tileSelectedIds,
                        onEnterSelection = if (activeBursts == null) {
                            onEnterSelection
                        } else {
                            remember(activeBursts, onEnterSelection, onSelectionChange) {
                                { id: Long? ->
                                    if (id != null && activeBursts.isFolded(id)) {
                                        onEnterSelection(null)
                                        onSelectionChange(activeBursts.realSelection(setOf(id)))
                                    } else {
                                        onEnterSelection(id)
                                    }
                                }
                            }
                        },
                        onToggleSelect = if (activeBursts == null) {
                            onToggleSelect
                        } else {
                            remember(activeBursts, onToggleSelect, onToggleSection) {
                                { id: Long ->
                                    if (activeBursts.isFolded(id)) {
                                        onToggleSection(activeBursts.realSelection(setOf(id)))
                                    } else {
                                        onToggleSelect(id)
                                    }
                                }
                            }
                        },
                        onSelectionChange = if (activeBursts == null) {
                            onSelectionChange
                        } else {
                            remember(activeBursts, onSelectionChange) {
                                { ids: Set<Long> -> onSelectionChange(activeBursts.realSelection(ids)) }
                            }
                        },
                        onToggleSection = if (activeBursts == null) {
                            onToggleSection
                        } else {
                            remember(activeBursts, onToggleSection) {
                                { ids: Set<Long> -> onToggleSection(activeBursts.realSelection(ids)) }
                            }
                        },
                        onOpenPhoto = if (activeBursts == null) {
                            onOpenPhoto
                        } else {
                            remember(activeBursts, toggleBurst, onOpenPhoto) {
                                { id: Long, origin: TransformOrigin ->
                                    if (activeBursts.isFolded(id)) {
                                        toggleBurst(id)
                                    } else {
                                        onOpenPhoto(id, origin)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                filterPending -> Spacer(Modifier.weight(1f).fillMaxWidth())
                filter.active -> FilterEmptyBody(
                    onClear = onClearFilter,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    compact = isLandscape
                )
                else -> GalleryEmptyBody(
                    listing = state.listing, message = state.message,
                    onRefresh = actions::refresh, onDisconnect = actions::disconnect,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    compact = isLandscape
                )
            }
        }
        AnimatedContent(
            targetState = selectionMode,
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = bottomHPadding, vertical = if (isLandscape) 6.dp else 16.dp),
            transitionSpec = {
                val transition = if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (slideInVertically(spring(0.92f, 560f)) { it / 2 } + fadeIn(tween(150, 20)))
                        .togetherWith(slideOutVertically(tween(140)) { it / 3 } + fadeOut(tween(100)))
                }
                transition.using(null)
            },
            label = "album tools"
        ) { selecting ->
            if (selecting) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = chosen.isNotEmpty(),
                    enter = if (reduceMotion) EnterTransition.None else panelEnter,
                    exit = if (reduceMotion) ExitTransition.None else panelExit
                ) {
                    SelectionDownload(
                        chosen = chosen,
                        state = state,
                        onFrame = onFrame,
                        onShare = actions::share,
                        onSave = { format ->
                            if (chosen.isNotEmpty()) {
                                actions.save(chosen.map { it.id }, format)
                                onExitSelection()
                            }
                        },
                        availableWidth = toolsMaxWidth,
                        compact = isLandscape,
                        preferMissing = filter.status == studio.rollport.SaveFilter.PARTIAL,
                        defaultFormat = actions.preferences.defaultFormat
                    )
                }
            } else if (state.shots.isNotEmpty()) {
                AlbumDock(
                    album = album,
                    shots = state.shots,
                    onSettings = onSettings,
                    onCalendar = { album.showCalendar(state) },
                    compact = isLandscape
                )
            } else {
                SettingsEntry(onSettings, size = if (isLandscape) 40.dp else 48.dp)
            }
        }
    }
}

@Composable
private fun FilterEmptyBody(
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Text(
                "没有匹配的照片",
                color = RollPalette.Ink,
                fontSize = if (compact) 15.sp else 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            Surface(
                onClick = onClear,
                shape = RoundedCornerShape(999.dp),
                color = RollPalette.Ink,
                contentColor = RollPalette.OnDark
            ) {
                Text(
                    "清除筛选",
                    modifier = Modifier.padding(
                        horizontal = if (compact) 16.dp else 20.dp,
                        vertical = if (compact) 8.dp else 10.dp
                    ),
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionDownload(
    chosen: List<Shot>,
    state: RollState,
    onFrame: (List<Shot>, DownloadFormat) -> Unit,
    onShare: (List<Shot>) -> Unit,
    onSave: (DownloadFormat) -> Unit,
    availableWidth: Dp,
    compact: Boolean = false,
    preferMissing: Boolean = false,
    defaultFormat: DownloadFormat = DownloadFormat.JPG
) {
    val reduceMotion = LocalReduceMotion.current
    val fontScale = LocalDensity.current.fontScale
    var requested by remember(preferMissing, defaultFormat) {
        mutableStateOf(if (preferMissing) DownloadFormat.BOTH else defaultFormat)
    }
    val jpg = remember(chosen) { chosen.any { it.jpeg != null } }
    val raw = remember(chosen) { chosen.any { it.negative != null } }
    val hasRawOnly = remember(chosen) { chosen.any { it.jpeg == null } }
    val format = when {
        !jpg -> DownloadFormat.BOTH
        !raw -> DownloadFormat.JPG
        else -> requested
    }
    val files = remember(chosen, format) { downloadQueue(chosen, format) }
    val pending = remember(files, state.saved) { files.filterNot { it.id in state.saved } }
    val pendingBytes = remember(pending) {
        if (pending.isEmpty()) "" else formatBytes(pending.sumOf { it.size })
    }
    val pendingCount = remember(chosen, format, state.saved) {
        chosen.count { shot -> shot.files(format).any { it.id !in state.saved } }
    }
    val hasMissingRaw = remember(preferMissing, chosen, state.saved) {
        preferMissing && chosen.any { shot -> shot.files(DownloadFormat.BOTH).any { it.id !in state.saved } }
    }
    val sharing = state.progress?.sharing == true
    val busy = state.progress != null
    val canShare = chosen.isNotEmpty() && !hasRawOnly && !busy
    val canFrame = files.isNotEmpty() && !busy
    val tight = availableWidth < 360.dp || fontScale > 1.2f
    val useCompactRow = compact && availableWidth >= 420.dp
    val omitBytes = (compact && (tight || availableWidth < 540.dp)) ||
        (!compact && fontScale > 1.35f && availableWidth < 360.dp)
    val sep = if (compact || tight) " · " else "  ·  "
    val title = when {
        sharing -> if (compact || tight) "准备分享…" else "正在准备分享…"
        busy -> if (compact || tight) "保存中…" else "正在保存…"
        files.isEmpty() -> "请选择照片"
        pending.isEmpty() -> if (hasMissingRaw) "JPG 已保存" else "已全部保存"
        preferMissing -> when {
            pending.all { it.raw } -> if (omitBytes) "补存 NEF" else "补存 NEF$sep$pendingBytes"
            pending.none { it.raw } -> if (omitBytes) "补存 JPG" else "补存 JPG$sep$pendingBytes"
            else -> if (omitBytes) {
                "补存 ${pending.size} 项"
            } else if (compact || tight) {
                "补存 ${pending.size} 项$sep$pendingBytes"
            } else {
                "补存 ${pending.size} 个文件$sep$pendingBytes"
            }
        }
        else -> if (omitBytes) "保存 $pendingCount 张" else "保存 $pendingCount 张$sep$pendingBytes"
    }
    val onFrameClick = {
        val batch = chosen.filter { it.jpeg != null || format == DownloadFormat.BOTH }
        if (batch.isNotEmpty()) onFrame(batch, format)
    }
    val onShareClick = {
        if (canShare) onShare(chosen)
    }
    val formatEnter = if (reduceMotion) EnterTransition.None else fadeIn(tween(150)) + expandHorizontally(tween(180))
    val formatExit = if (reduceMotion) ExitTransition.None else fadeOut(tween(110)) + shrinkHorizontally(tween(150))

    if (useCompactRow) {
        val gap = if (tight) 6.dp else 8.dp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                AnimatedVisibility(jpg && raw, enter = formatEnter, exit = formatExit) {
                    FormatChoice(requested, { requested = it })
                }
                FrameButton(enabled = canFrame) { onFrameClick() }
            }
            ShareButton(
                enabled = canShare,
                onClick = onShareClick,
                compact = true
            )
            RollPrimaryPillButton(
                text = title,
                enabled = pending.isNotEmpty() && !busy,
                loading = busy,
                onClick = { onSave(format) },
                leadingIcon = if (pending.isNotEmpty() && !busy) {
                    { RollIcons.Download(RollPalette.OnDark, size = 16.dp) }
                } else null,
                modifier = Modifier.widthIn(min = if (tight) 136.dp else 164.dp)
            )
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FlowRow(
                modifier = Modifier.padding(bottom = if (compact) 6.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(
                    visible = jpg && raw,
                    enter = if (reduceMotion) EnterTransition.None else panelEnter,
                    exit = if (reduceMotion) ExitTransition.None else panelExit
                ) {
                    FormatChoice(requested, { requested = it })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FrameButton(enabled = canFrame) { onFrameClick() }
                    ShareButton(
                        enabled = canShare,
                        onClick = onShareClick,
                        compact = compact
                    )
                }
            }
            RollPrimaryPillButton(
                text = title,
                enabled = pending.isNotEmpty() && !busy,
                loading = busy,
                onClick = { onSave(format) },
                leadingIcon = if (pending.isNotEmpty() && !busy) {
                    { RollIcons.Download(RollPalette.OnDark, size = if (compact) 16.dp else 17.dp) }
                } else null,
                modifier = Modifier.widthIn(min = if (tight) 168.dp else 218.dp)
            )
        }
    }
}

@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    hasPhotos: Boolean,
    onCancel: () -> Unit,
    onToggleSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 34.dp else 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)
        ) {
            Text(
                text = "取消",
                color = RollPalette.InkSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onCancel)
                    .padding(horizontal = 4.dp, vertical = if (compact) 4.dp else 6.dp)
            )
            Text(
                text = if (selectedCount == 0) "拖动选择照片" else "已选 $selectedCount 张",
                color = RollPalette.Ink,
                fontSize = 15.sp,
                fontFamily = RollSans,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        if (hasPhotos) {
            Surface(
                onClick = onToggleSelectAll,
                shape = RoundedCornerShape(16.dp),
                color = RollPalette.Surface,
                border = BorderStroke(0.8.dp, RollPalette.BorderStrong)
            ) {
                Text(
                    text = if (allSelected) "取消全选" else "全选",
                    color = RollPalette.Ink,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(
                        horizontal = if (compact) 10.dp else 12.dp,
                        vertical = if (compact) 4.dp else 6.dp
                    )
                )
            }
        }
    }
}

@Composable
private fun GalleryEmptyBody(
    listing: Boolean,
    message: String,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    if (compact) {
        Row(
            modifier = modifier.padding(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtwork(loading = listing)
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (listing) "正在读取相机照片…" else message.ifBlank { "相机中暂无可读取的照片" },
                    color = RollPalette.InkSecondary,
                    fontSize = 13.5.sp,
                    fontFamily = RollSans
                )
                if (!listing) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RollPrimaryPillButton(
                            text = "重新读取",
                            onClick = onRefresh,
                            modifier = Modifier.widthIn(min = 116.dp)
                        )
                        Surface(
                            onClick = onDisconnect,
                            shape = RoundedCornerShape(26.dp),
                            color = RollPalette.Surface,
                            border = BorderStroke(0.8.dp, RollPalette.BorderStrong),
                            modifier = Modifier.height(46.dp)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "断开",
                                    color = RollPalette.Ink,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AlbumArtwork(loading = listing)
        if (listing) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "正在读取相机照片…",
                color = RollPalette.InkSecondary,
                fontSize = 13.5.sp,
                fontFamily = RollSans
            )
        } else {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message.ifBlank { "相机中暂无可读取的照片" },
                color = RollPalette.InkSecondary,
                fontSize = 13.5.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RollPrimaryPillButton(
                    text = "重新读取",
                    onClick = onRefresh,
                    modifier = Modifier.widthIn(min = 128.dp)
                )
                Surface(
                    onClick = onDisconnect,
                    shape = RoundedCornerShape(26.dp),
                    color = RollPalette.Surface,
                    border = BorderStroke(0.8.dp, RollPalette.BorderStrong),
                    modifier = Modifier.height(52.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "断开",
                            color = RollPalette.Ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
