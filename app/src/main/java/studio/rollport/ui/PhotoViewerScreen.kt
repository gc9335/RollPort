package studio.rollport.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.rollport.Shot
import studio.rollport.DownloadFormat
import studio.rollport.Preview
import studio.rollport.RollActions
import studio.rollport.RollState

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhotoViewerScreen(
    state: RollState,
    actions: RollActions,
    cache: RollMediaCache,
    initialPhotoId: Long,
    onCurrentPhotoChanged: (Long) -> Unit,
    onBack: () -> Unit,
    onFrame: (Shot, Preview, DownloadFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    val photos = state.shots
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val startIndex = remember(initialPhotoId, state.session) {
        photos.indexOfFirst { it.id == initialPhotoId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0)),
        pageCount = { photos.size }
    )
    val scope = rememberCoroutineScope()

    val currentIndex = pagerState.currentPage.coerceIn(0, photos.lastIndex)
    val currentShot = photos[currentIndex]
    val currentPhoto = currentShot.cover
    var requested by remember(state.session) { mutableStateOf(DownloadFormat.JPG) }
    val format = when {
        currentShot.paired -> requested
        currentPhoto.raw -> DownloadFormat.BOTH
        else -> DownloadFormat.JPG
    }
    val output = currentShot.files(format)

    LaunchedEffect(currentShot.id) {
        onCurrentPhotoChanged(currentShot.id)
    }

    // 当前页的缩放状态：放大后锁住 Pager 横滑以便拖拽查看细节
    var zoomedIn by remember(currentPhoto.id) { mutableStateOf(false) }
    var currentPreview by remember(state.session, currentShot) {
        mutableStateOf(cache.getPreview(state.session, currentShot))
    }
    val info = currentPreview?.info ?: studio.rollport.CaptureInfo()
    var showInfo by remember(currentPhoto.id) { mutableStateOf(false) }
    if (showInfo) CaptureSheet(currentShot, info) { showInfo = false }

    val isSaved = output.all { it.id in state.saved }
    val formatTag = remember(currentPhoto.name, currentPhoto.raw) { photoFormatTag(currentPhoto) }
    val previewBitmap = currentPreview?.bitmap
    val swapSpecDimensions = previewBitmap != null &&
        previewBitmap.width > 0 &&
        previewBitmap.height > 0 &&
        previewBitmap.width != previewBitmap.height &&
        currentPhoto.width > 0 &&
        currentPhoto.height > 0 &&
        currentPhoto.width != currentPhoto.height &&
        (previewBitmap.width > previewBitmap.height) != (currentPhoto.width > currentPhoto.height)
    val displayPhoto = currentPhoto.copy(
        width = if (swapSpecDimensions) currentPhoto.height else currentPhoto.width,
        height = if (swapSpecDimensions) currentPhoto.width else currentPhoto.height,
        size = output.sumOf { it.size }
    )
    val specLine = photoSpecLine(displayPhoto, info.taken)
    val isDownloading = state.progress != null

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(RollPalette.Paper)
    ) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        val settledIndex = pagerState.settledPage.coerceIn(0, photos.lastIndex)
        val hasPrev = currentIndex > 0
        val hasNext = currentIndex < photos.lastIndex
        val saveLabel = when {
            isDownloading -> "保存中…"
            isSaved -> "已保存"
            currentShot.paired && format == DownloadFormat.BOTH -> "一起保存"
            currentPhoto.raw -> "保存 $formatTag"
            else -> "保存 JPG"
        }

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !zoomedIn,
                    key = { idx -> photos.getOrNull(idx)?.let { "${state.session}_${it.id}" } ?: "${state.session}_$idx" },
                    pageSpacing = 12.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) { pageIndex ->
                    val shot = photos.getOrNull(pageIndex) ?: return@HorizontalPager
                    val isCurrentPage = pageIndex == currentIndex
                    val shouldLoadPreview = pageIndex == settledIndex
                    ZoomablePhotoPage(
                        modifier = Modifier.graphicsLayer {
                            val distance = abs(pagerState.currentPage - pageIndex + pagerState.currentPageOffsetFraction)
                                .coerceAtMost(1f)
                            scaleY = 1f - distance * 0.055f
                            scaleX = scaleY
                            alpha = 1f - distance * 0.24f
                        },
                        session = state.session,
                        shot = shot,
                        isCurrentPage = isCurrentPage,
                        shouldLoadPreview = shouldLoadPreview,
                        cache = cache,
                        loadThumb = { actions.thumb(it, dense = true) },
                        loadPreview = actions::preview,
                        onZoomChange = { zoom ->
                            if (isCurrentPage) zoomedIn = zoom
                        },
                        onResolved = { preview ->
                            if (isCurrentPage) currentPreview = preview
                        }
                    )
                }

                Column(
                    modifier = Modifier
                        .width(238.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RollCircleIconButton(onClick = onBack, size = 32.dp) {
                            RollIcons.ChevronLeft(color = RollPalette.Ink, size = 16.dp)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = currentPhoto.name,
                                color = RollPalette.Ink,
                                fontSize = 13.5.sp,
                                fontFamily = RollSans,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = RollPalette.SurfaceSubtle,
                                    border = BorderStroke(0.8.dp, RollPalette.BorderStrong)
                                ) {
                                    Text(
                                        text = if (currentShot.paired) "JPG + NEF" else formatTag,
                                        color = RollPalette.Ink,
                                        fontSize = 9.5.sp,
                                        fontFamily = RollSans,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                Text(
                                    text = "${currentIndex + 1}/${photos.size}",
                                    color = RollPalette.InkMuted,
                                    fontSize = 11.5.sp,
                                    fontFamily = RollSans,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                    ) {
                        CaptureSummary(info, specLine, onOpen = { showInfo = true })
                        AnimatedVisibility(currentShot.paired, enter = panelEnter, exit = panelExit) {
                            FormatChoice(
                                value = requested,
                                onChange = { if (!isDownloading) requested = it },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        FrameButton(enabled = currentPreview?.bitmap != null && !isDownloading) {
                            currentPreview?.let { onFrame(currentShot, it, format) }
                        }
                        RollFeedback(
                            progress = state.progress,
                            message = state.message,
                            onCancel = actions::cancel,
                            belowPhoto = true
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .alpha(if (hasPrev) 1f else 0.28f)
                                .clickable(enabled = hasPrev, role = Role.Button) {
                                    scope.launch {
                                        pagerState.animateScrollToPage((currentIndex - 1).coerceAtLeast(0))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            RollIcons.ChevronLeft(color = RollPalette.Ink, size = 20.dp)
                        }

                        RollPrimaryPillButton(
                            text = saveLabel,
                            onClick = { actions.save(listOf(currentShot.id), format) },
                            enabled = !isDownloading,
                            loading = isDownloading,
                            containerColor = if (isSaved) RollPalette.Surface else RollPalette.Ink,
                            contentColor = if (isSaved) RollPalette.Ink else RollPalette.OnDark,
                            leadingIcon = {
                                if (isSaved) {
                                    RollIcons.Check(color = RollPalette.Accent, size = 15.dp)
                                } else {
                                    RollIcons.Download(color = RollPalette.OnDark, size = 15.dp)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .alpha(if (hasNext) 1f else 0.28f)
                                .clickable(enabled = hasNext, role = Role.Button) {
                                    scope.launch {
                                        pagerState.animateScrollToPage((currentIndex + 1).coerceAtMost(photos.lastIndex))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            RollIcons.ChevronRight(color = RollPalette.Ink, size = 20.dp)
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        val horizontalPad = if (maxWidth < 380.dp) 16.dp else 20.dp
        val compactHeight = maxHeight < 700.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalPad)
                .padding(top = 12.dp, bottom = if (compactHeight) 14.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部：返回 + 文件名 + 格式胶囊 + 序号 + 右侧较小已保存标识（移除双 weight 避免截断文件名）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    RollIcons.ChevronLeft(color = RollPalette.Ink, size = 18.dp)
                }

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = currentPhoto.name,
                        color = RollPalette.Ink,
                        fontSize = 14.5.sp,
                        fontFamily = RollSans,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = RollPalette.SurfaceSubtle,
                        border = BorderStroke(0.8.dp, RollPalette.BorderStrong)
                    ) {
                        Text(
                            text = if (currentShot.paired) "JPG + NEF" else formatTag,
                            color = RollPalette.Ink,
                            fontSize = 10.sp,
                            fontFamily = RollSans,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Text(
                        text = "${currentIndex + 1}/${photos.size}",
                        color = RollPalette.InkMuted,
                        fontSize = 12.sp,
                        fontFamily = RollSans,
                        maxLines = 1
                    )
                }

            }

            Spacer(modifier = Modifier.height(if (compactHeight) 10.dp else 16.dp))

            // 中央圆角大图画框：支持左右滑翻页 + 双指/双击缩放（仅当前停稳页拉取 preview，相邻页仅加载缩略图）
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomedIn,
                key = { idx -> photos.getOrNull(idx)?.let { "${state.session}_${it.id}" } ?: "${state.session}_$idx" },
                pageSpacing = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { pageIndex ->
                val shot = photos.getOrNull(pageIndex) ?: return@HorizontalPager
                val isCurrentPage = pageIndex == currentIndex
                val shouldLoadPreview = pageIndex == settledIndex
                ZoomablePhotoPage(
                    modifier = Modifier.graphicsLayer {
                        val distance = abs(pagerState.currentPage - pageIndex + pagerState.currentPageOffsetFraction)
                            .coerceAtMost(1f)
                        scaleY = 1f - distance * 0.055f
                        scaleX = scaleY
                        alpha = 1f - distance * 0.24f
                    },
                    session = state.session,
                    shot = shot,
                    isCurrentPage = isCurrentPage,
                    shouldLoadPreview = shouldLoadPreview,
                    cache = cache,
                    loadThumb = { actions.thumb(it, dense = true) },
                    loadPreview = actions::preview,
                    onZoomChange = { zoom ->
                        if (isCurrentPage) zoomedIn = zoom
                    },
                    onResolved = { preview ->
                        if (isCurrentPage) currentPreview = preview
                    }
                )
            }

            Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 20.dp))

            CaptureSummary(info, specLine, onOpen = { showInfo = true })

            Row(Modifier.padding(top = 11.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedVisibility(currentShot.paired, enter = panelEnter, exit = panelExit) {
                    FormatChoice(value = requested, onChange = { if (!isDownloading) requested = it })
                }
                FrameButton(enabled = currentPreview?.bitmap != null && !isDownloading) {
                    currentPreview?.let { onFrame(currentShot, it, format) }
                }
            }
            RollFeedback(
                progress = state.progress,
                message = state.message,
                onCancel = actions::cancel,
                belowPhoto = true
            )

            Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 20.dp))

            // 底部三联操作：上一张 / 保存原图 / 下一张
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .alpha(if (hasPrev) 1f else 0.28f)
                        .clickable(enabled = hasPrev, role = Role.Button) {
                            scope.launch {
                                pagerState.animateScrollToPage((currentIndex - 1).coerceAtLeast(0))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    RollIcons.ChevronLeft(color = RollPalette.Ink, size = 22.dp)
                }

                RollPrimaryPillButton(
                    text = saveLabel,
                    onClick = { actions.save(listOf(currentShot.id), format) },
                    enabled = !isDownloading,
                    loading = isDownloading,
                    containerColor = if (isSaved) RollPalette.Surface else RollPalette.Ink,
                    contentColor = if (isSaved) RollPalette.Ink else RollPalette.OnDark,
                    leadingIcon = {
                        if (isSaved) {
                            RollIcons.Check(color = RollPalette.Accent, size = 17.dp)
                        } else {
                            RollIcons.Download(color = RollPalette.OnDark, size = 17.dp)
                        }
                    },
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 10.dp)
                        .widthIn(min = 164.dp, max = 228.dp)
                )

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .alpha(if (hasNext) 1f else 0.28f)
                        .clickable(enabled = hasNext, role = Role.Button) {
                            scope.launch {
                                pagerState.animateScrollToPage((currentIndex + 1).coerceAtMost(photos.lastIndex))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    RollIcons.ChevronRight(color = RollPalette.Ink, size = 22.dp)
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    session: Int,
    shot: Shot,
    isCurrentPage: Boolean,
    shouldLoadPreview: Boolean,
    cache: RollMediaCache,
    loadThumb: suspend (Shot) -> Bitmap?,
    loadPreview: suspend (Shot) -> Preview,
    onZoomChange: (Boolean) -> Unit,
    onResolved: (Preview?) -> Unit,
    modifier: Modifier = Modifier
) {
    val photo = shot.cover
    var thumbBitmap by remember(session, photo) {
        mutableStateOf(cache.getThumb(session, shot, dense = true))
    }
    var loadingThumb by remember(session, photo) {
        mutableStateOf(thumbBitmap == null)
    }
    var previewState by remember(session, shot) {
        mutableStateOf(cache.getPreview(session, shot))
    }
    var loadingPreview by remember(session, shot) {
        mutableStateOf(false)
    }

    var scale by remember(session, photo) { mutableFloatStateOf(1f) }
    var offset by remember(session, photo) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val zoomScope = rememberCoroutineScope()
    var zoomJob by remember { mutableStateOf<Job?>(null) }
    fun zoomTo(target: Float, tap: Offset = Offset.Zero) {
        zoomJob?.cancel()
        val startScale = scale
        val startOffset = offset
        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
        val finish = clampOffset((center - tap) * (target - 1f), target, boxSize)
        zoomJob = zoomScope.launch {
            animate(0f, 1f, animationSpec = tween(235)) { fraction, _ ->
                scale = startScale + (target - startScale) * fraction
                offset = startOffset + (finish - startOffset) * fraction
            }
        }
    }

    // 切离当前页时自动复位缩放
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && scale != 1f) {
            zoomJob?.cancel()
            scale = 1f
            offset = Offset.Zero
        } else if (isCurrentPage) {
            onResolved(previewState)
        }
    }

    // Only communicate a change in paging mode. Continuous pinch values stay in the drawing layer.
    val magnified by remember(session, photo) { derivedStateOf { scale > 1.02f } }
    LaunchedEffect(isCurrentPage, magnified) {
        if (isCurrentPage) onZoomChange(magnified)
    }

    // 相邻页与当前页均先轻量加载缩略图
    LaunchedEffect(session, photo) {
        if (thumbBitmap == null) {
            loadingThumb = true
            try {
                val loadedThumb = loadThumb(shot)
                if (loadedThumb != null) {
                    cache.putThumb(session, shot, loadedThumb, dense = true)
                    thumbBitmap = loadedThumb
                }
            } finally {
                loadingThumb = false
            }
        } else {
            loadingThumb = false
        }
    }

    // 仅对当前停稳页调用 loadPreview，切走时自动取消，避免预拉多张原图/大图
    LaunchedEffect(session, shot, shouldLoadPreview) {
        if (!shouldLoadPreview) return@LaunchedEffect
        val cachedPrev = cache.getPreview(session, shot)
        if (cachedPrev != null) {
            previewState = cachedPrev
            loadingPreview = false
            onResolved(cachedPrev)
        } else {
            loadingPreview = true
            try {
                val loadedPrev = runCatching { loadPreview(shot) }.getOrNull()
                if (loadedPrev != null) {
                    cache.putPreview(session, shot, loadedPrev)
                    previewState = loadedPrev
                    onResolved(loadedPrev)
                }
            } finally {
                loadingPreview = false
            }
        }
    }

    val displayBitmap = previewState?.bitmap ?: thumbBitmap
    val previewBadge = when {
        displayBitmap == null -> ""
        previewState?.bitmap == null -> "缩略图"
        previewState?.isThumbnail == true -> "预览"
        else -> ""
    }

    val frameShape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(frameShape)
            .background(if (displayBitmap == null) RollPalette.SurfaceSubtle else RollPalette.Paper)
            .onSizeChanged { boxSize = it }
            .pointerInput(session, photo) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        zoomTo(if (scale > 1.05f) 1f else 2.4f, tap)
                    }
                )
            }
            .pointerInput(session, photo) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    zoomJob?.cancel()
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 4.5f)
                            scale = newScale
                            offset = if (newScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                clampOffset(offset + panChange, newScale, boxSize)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1.02f && pointerCount == 1) {
                            val panChange = event.calculatePan()
                            if (panChange != Offset.Zero) {
                                offset = clampOffset(offset + panChange, scale, boxSize)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (scale < 1.03f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (displayBitmap != null) {
            Crossfade(
                targetState = displayBitmap,
                animationSpec = tween(165),
                label = "preview resolution",
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
            ) { bitmap ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                        contentDescription = photo.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                            .clip(frameShape)
                    )
                }
            }
        } else if (loadingPreview || loadingThumb) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = RollPalette.Ink
                )
                Text(
                    text = "加载预览…",
                    color = RollPalette.InkMuted,
                    fontSize = 12.sp,
                    fontFamily = RollSans
                )
            }
        } else {
            Text(
                text = "暂无预览图，可直接保存原图",
                color = RollPalette.InkMuted,
                fontSize = 12.5.sp,
                fontFamily = RollSans
            )
        }

        // 右上角克制微标：明确区分预览图与原图
        if (previewBadge.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x991A1A18))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (loadingPreview) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        strokeWidth = 1.4.dp,
                        color = RollPalette.OnDark
                    )
                }
                Text(
                    text = previewBadge,
                    color = RollPalette.OnDark,
                    fontSize = 10.sp,
                    fontFamily = RollSans
                )
            }
        }

        // 放大时左下角一键还原
        if (magnified) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xA61A1A18))
                    .clickable(role = Role.Button) { zoomTo(1f) }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                val tenths by remember(session, photo) { derivedStateOf { (scale * 10f).roundToInt() } }
                Text(
                    text = "${tenths / 10}.${tenths % 10}× · 还原",
                    color = RollPalette.OnDark,
                    fontSize = 10.5.sp,
                    fontFamily = RollSans
                )
            }
        }
    }
}

private fun clampOffset(candidate: Offset, scale: Float, container: IntSize): Offset {
    if (container.width <= 0 || container.height <= 0 || scale <= 1f) return Offset.Zero
    val maxX = ((container.width * (scale - 1f)) / 2f).coerceAtLeast(0f)
    val maxY = ((container.height * (scale - 1f)) / 2f).coerceAtLeast(0f)
    return Offset(
        x = candidate.x.coerceIn(-maxX, maxX),
        y = candidate.y.coerceIn(-maxY, maxY)
    )
}
