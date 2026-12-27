package studio.rollport.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    onOpenDiagnostics: () -> Unit,
    onLocation: () -> Unit,
    onLocalFrame: () -> Unit,
    onFrame: (List<Shot>, DownloadFormat) -> Unit,
    modifier: Modifier = Modifier
) {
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

        Column(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = selectionMode,
                transitionSpec = {
                    (slideInVertically(tween(205)) { -it / 3 } + fadeIn(tween(155, 40)))
                        .togetherWith(slideOutVertically(tween(150)) { it / 3 } + fadeOut(tween(100)))
                },
                label = "selection toolbar"
            ) { selecting ->
                if (selecting) {
                    SelectionTopBar(
                        selectedCount = chosen.size,
                        allSelected = state.shots.isNotEmpty() && chosen.size == state.shots.size,
                        hasPhotos = state.shots.isNotEmpty(),
                        onCancel = onExitSelection,
                        onToggleSelectAll = onToggleSelectAll,
                        modifier = Modifier.padding(horizontal = 17.dp, vertical = headerVPad),
                        compact = isLandscape
                    )
                } else {
                    AlbumHeader(
                        state = state,
                        onSelect = { onEnterSelection(null) },
                        album = album,
                        onLeaveSubView = leaveSubView,
                        leaveDescription = leaveLabel,
                        onRefresh = actions::refresh,
                        onDiagnostics = onOpenDiagnostics,
                        onLocation = onLocation,
                        onLocalFrame = onLocalFrame,
                        onDisconnect = actions::disconnect,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = headerVPad),
                        compact = isLandscape
                    )
                }
            }
            RollFeedback(
                progress = state.progress,
                message = if (state.shots.isEmpty()) "" else state.message,
                onCancel = actions::cancel,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            when {
                state.shots.isNotEmpty() -> AlbumTimeline(
                    state, actions, cache, album, months, selectionMode, selectedIds, onEnterSelection,
                    onToggleSelect, onSelectionChange, onToggleSection, onOpenPhoto, Modifier.weight(1f)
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
            targetState = selectionMode, contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = if (isLandscape) 6.dp else 16.dp),
            transitionSpec = {
                (slideInVertically(spring(0.84f, 500f)) { it } + fadeIn(tween(180, 40)))
                    .togetherWith(slideOutVertically(tween(160)) { it } + fadeOut(tween(120)))
            }, label = "album tools"
        ) { selecting ->
            if (selecting) {
                androidx.compose.animation.AnimatedVisibility(chosen.isNotEmpty(), enter = panelEnter, exit = panelExit) {
                    SelectionDownload(chosen, state, onFrame, compact = isLandscape, onSave = { format ->
                        if (chosen.isNotEmpty()) {
                            actions.save(chosen.map { it.id }, format)
                            onExitSelection()
                        }
                    })
                }
            } else if (state.shots.isNotEmpty()) {
                AlbumDock(album, state.shots, onCalendar = { album.showCalendar(state) }, compact = isLandscape)
            }
        }
    }
}

@Composable
private fun SelectionDownload(
    chosen: List<Shot>, state: RollState,
    onFrame: (List<Shot>, DownloadFormat) -> Unit, onSave: (DownloadFormat) -> Unit,
    compact: Boolean = false
) {
    var requested by remember { mutableStateOf(DownloadFormat.JPG) }
    val jpg = chosen.any { it.jpeg != null }
    val raw = chosen.any { it.negative != null }
    val format = when {
        !jpg -> DownloadFormat.BOTH
        !raw -> DownloadFormat.JPG
        else -> requested
    }
    val files = remember(chosen, format) { downloadQueue(chosen, format) }
    val pending = remember(files, state.saved) { files.filterNot { it.id in state.saved } }
    val title = when {
        state.progress != null -> "正在保存…"
        files.isEmpty() -> "请选择照片"
        pending.isEmpty() -> "已全部保存"
        else -> {
            val count = chosen.count { shot -> shot.files(format).any { it.id !in state.saved } }
            "保存 $count 张  ·  ${formatBytes(pending.sumOf { it.size })}"
        }
    }
    if (compact) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(jpg && raw, enter = panelEnter, exit = panelExit) {
                FormatChoice(requested, { requested = it })
            }
            FrameButton(enabled = files.isNotEmpty() && state.progress == null) {
                val batch = chosen.filter { it.jpeg != null || format == DownloadFormat.BOTH }
                if (batch.isNotEmpty()) onFrame(batch, format)
            }
            RollPrimaryPillButton(
                text = title,
                enabled = pending.isNotEmpty() && state.progress == null,
                loading = state.progress != null,
                onClick = { onSave(format) },
                leadingIcon = if (pending.isNotEmpty()) {
                    { RollIcons.Download(RollPalette.OnDark, size = 16.dp) }
                } else null,
                modifier = Modifier.widthIn(min = 176.dp)
            )
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedVisibility(jpg && raw, enter = panelEnter, exit = panelExit) {
                    FormatChoice(requested, { requested = it })
                }
                FrameButton(enabled = files.isNotEmpty() && state.progress == null) {
                    val batch = chosen.filter { it.jpeg != null || format == DownloadFormat.BOTH }
                    if (batch.isNotEmpty()) onFrame(batch, format)
                }
            }
            RollPrimaryPillButton(
                text = title,
                enabled = pending.isNotEmpty() && state.progress == null,
                loading = state.progress != null,
                onClick = { onSave(format) },
                leadingIcon = if (pending.isNotEmpty()) {
                    { RollIcons.Download(RollPalette.OnDark, size = 17.dp) }
                } else null,
                modifier = Modifier.widthIn(min = 218.dp)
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
            .height(if (compact) 34.dp else 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "取消",
                color = RollPalette.InkSecondary,
                fontSize = 14.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onCancel)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            )
            Text(
                text = if (selectedCount == 0) "拖动选择照片" else "已选 $selectedCount 张",
                color = RollPalette.Ink,
                fontSize = 15.sp,
                fontFamily = RollSans,
                fontWeight = FontWeight.SemiBold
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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
