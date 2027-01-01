package studio.rollport.ui

import androidx.activity.compose.BackHandler
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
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

private class PageTransformSnapshot {
    var scale: Float = 1f
    var offset: Offset = Offset.Zero
}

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
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    transitionProgress: () -> Float = { 1f },
    sourceRectInRoot: () -> Rect? = { null },
    sourceCornerDp: () -> Dp = { 7.dp },
    preferMissing: Boolean = false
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
    val reduceMotion = LocalReduceMotion.current
    var pageJumpJob by remember { mutableStateOf<Job?>(null) }
    var pendingPage by remember { mutableStateOf<Int?>(null) }
    val viewerRootHolder = remember { arrayOf(Offset.Zero) }
    val frameRectHolder = remember { arrayOfNulls<Rect>(1) }
    val currentTransform = remember { PageTransformSnapshot() }
    val returnTransform = remember { PageTransformSnapshot() }

    val currentIndex = pagerState.currentPage.coerceIn(0, photos.lastIndex)
    val currentShot = photos[currentIndex]
    val currentPhoto = currentShot.cover

    fun stepPage(delta: Int) {
        val base = if (pageJumpJob?.isActive == true) (pendingPage ?: currentIndex) else currentIndex
        val target = (base + delta).coerceIn(0, photos.lastIndex)
        if (target == currentIndex && pageJumpJob?.isActive != true) return
        pendingPage = target
        pageJumpJob?.cancel()
        pageJumpJob = scope.launch {
            try {
                if (reduceMotion) pagerState.scrollToPage(target)
                else pagerState.animateScrollToPage(target)
            } finally {
                if (pendingPage == target) pendingPage = null
            }
        }
    }

    var showFilmstrip by remember(state.session) { mutableStateOf(false) }

    LaunchedEffect(interactive) {
        if (!interactive) showFilmstrip = false
    }

    val handleBack: () -> Unit = {
        if (showFilmstrip) showFilmstrip = false else onBack()
    }

    BackHandler(enabled = interactive && showFilmstrip) {
        showFilmstrip = false
    }

    fun jumpToPage(targetIndex: Int) {
        val target = targetIndex.coerceIn(0, photos.lastIndex)
        if (target == currentIndex && pageJumpJob?.isActive != true) return
        val distance = abs(target - currentIndex)
        pendingPage = target
        pageJumpJob?.cancel()
        pageJumpJob = scope.launch {
            try {
                if (reduceMotion || distance > 2) {
                    pagerState.scrollToPage(target)
                } else {
                    pagerState.animateScrollToPage(target)
                }
            } finally {
                if (pendingPage == target) pendingPage = null
            }
        }
    }

    val initialFormat = if (preferMissing) DownloadFormat.BOTH else actions.preferences.defaultFormat
    var requested by remember(state.session, preferMissing, initialFormat) {
        mutableStateOf(initialFormat)
    }
    val format = when {
        currentShot.paired -> requested
        currentPhoto.raw -> DownloadFormat.BOTH
        else -> DownloadFormat.JPG
    }
    val output = remember(currentShot, format) { currentShot.files(format) }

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

    val isSaved = remember(output, state.saved) { output.all { it.id in state.saved } }
    val allFiles = remember(currentShot) { currentShot.files(DownloadFormat.BOTH) }
    val jpgSaved = remember(allFiles, state.saved) {
        allFiles.any { !it.raw && it.id in state.saved }
    }
    val rawFile = remember(allFiles) { allFiles.firstOrNull { it.raw } }
    val rawSaved = remember(rawFile, state.saved) {
        rawFile != null && rawFile.id in state.saved
    }
    val rawTag = remember(rawFile?.name, rawFile?.raw) {
        rawFile?.let { photoFormatTag(it) } ?: "RAW"
    }
    val formatTag = remember(currentPhoto.name, currentPhoto.raw) { photoFormatTag(currentPhoto) }
    val previewBitmap = currentPreview?.bitmap
    val specLine = remember(currentPhoto, previewBitmap, output, info.taken) {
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
        photoSpecLine(displayPhoto, info.taken)
    }
    val isDownloading = state.progress != null
    val isSharing = state.progress?.sharing == true
    val isSaving = isDownloading && !isSharing
    val hasJpg = remember(allFiles) { allFiles.any { !it.raw } }
    val canShare = interactive && hasJpg && previewBitmap != null && !isDownloading

    // 仅在转场进行中（p < 1）且未开启系统减少动画时才挂载单一裁剪过渡层；静止看图零额外图层
    val transitionActive by remember(reduceMotion) {
        derivedStateOf { !reduceMotion && transitionProgress() < 0.999f }
    }
    val pageSettled by remember(pagerState, currentIndex) {
        derivedStateOf {
            !pagerState.isScrollInProgress && pagerState.settledPage == currentIndex
        }
    }
    val canPrefetch = actions.preferences.prefetchJpeg &&
        interactive &&
        !transitionActive &&
        pageSettled &&
        previewBitmap != null &&
        hasJpg &&
        !jpgSaved &&
        !showFilmstrip &&
        !showInfo &&
        !isDownloading &&
        !state.listing
    LaunchedEffect(state.session, currentShot, canPrefetch) {
        if (canPrefetch) {
            actions.prefetch(currentShot)
        }
    }
    // 关闭瞬间同步锁定当前放大倍率和偏移，避免首帧跳回 1×；完全展开后复位
    var wasInteractive by remember { mutableStateOf(interactive) }
    if (wasInteractive && !interactive) {
        returnTransform.scale = currentTransform.scale
        returnTransform.offset = currentTransform.offset
    } else if (interactive && !transitionActive) {
        returnTransform.scale = 1f
        returnTransform.offset = Offset.Zero
    }
    wasInteractive = interactive
    val heroBitmap = if (transitionActive) {
        previewBitmap
            ?: cache.getThumb(state.session, currentShot, dense = false)
            ?: cache.getThumb(state.session, currentShot, dense = true)
    } else {
        null
    }
    val canDrawHeroOverlay = transitionActive &&
        heroBitmap != null &&
        heroBitmap.width > 0 &&
        heroBitmap.height > 0 &&
        sourceRectInRoot() != null

    // 顶/底/侧栏使用小范围 ModulateAlpha（无离屏 FBO）：展开随进度细腻渐显、返回起手先淡出，且只依赖 p 保证中途打断连续
    val chromeModifier = Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        val p = transitionProgress().coerceIn(0f, 1f)
        if (reduceMotion) {
            alpha = p
        } else {
            val u = ((p - 0.34f) / 0.66f).coerceIn(0f, 1f)
            alpha = u * u
            translationY = (1f - u) * 14f
        }
    }
    val heroFrameModifier = Modifier
        .onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            val sz = coords.size
            if (sz.width > 0 && sz.height > 0) {
                frameRectHolder[0] = Rect(pos.x, pos.y, pos.x + sz.width, pos.y + sz.height)
            }
        }
        .drawWithContent {
            val p = transitionProgress()
            if (p >= 0.999f || (!canDrawHeroOverlay && (reduceMotion || p >= 0.12f))) {
                drawContent()
            }
        }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                viewerRootHolder[0] = coords.positionInRoot()
            }
    ) {
        // 位于内容后方的背景兄弟节点：在 drawBehind 直接画带 alpha 的实色（无全屏离屏合成），并拦截空白防点穿
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val p = transitionProgress()
                    val a = if (reduceMotion) p else (p / 0.65f).coerceIn(0f, 1f)
                    if (a > 0.004f) {
                        drawRect(RollPalette.Paper.copy(alpha = a))
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
        )
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        val settledIndex = pagerState.settledPage.coerceIn(0, photos.lastIndex)
        val hasPrev = currentIndex > 0
        val hasNext = currentIndex < photos.lastIndex
        val saveLabel = when {
            isSaving -> "保存中…"
            isSaved -> when {
                currentShot.paired && !rawSaved -> "已保存 JPG"
                currentShot.paired && !jpgSaved -> "已保存 $rawTag"
                else -> "已保存"
            }
            currentShot.paired && jpgSaved && !rawSaved -> "补存 $rawTag"
            currentShot.paired && !jpgSaved && rawSaved -> "补存 JPG"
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
                    userScrollEnabled = interactive && !zoomedIn,
                    key = { idx -> photos.getOrNull(idx)?.let { "${state.session}_${it.id}" } ?: "${state.session}_$idx" },
                    pageSpacing = 12.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(heroFrameModifier)
                ) { pageIndex ->
                    val shot = photos.getOrNull(pageIndex) ?: return@HorizontalPager
                    val isCurrentPage = pageIndex == currentIndex
                    val shouldLoadPreview = pageIndex == settledIndex
                    ZoomablePhotoPage(
                        modifier = Modifier.graphicsLayer {
                            if (!reduceMotion) {
                                val distance = abs(pagerState.currentPage - pageIndex + pagerState.currentPageOffsetFraction)
                                    .coerceAtMost(1f)
                                scaleY = 1f - distance * 0.055f
                                scaleX = scaleY
                            }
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
                        onTransformChange = { s, off ->
                            if (isCurrentPage) {
                                currentTransform.scale = s
                                currentTransform.offset = off
                            }
                        },
                        onResolved = { preview ->
                            if (isCurrentPage) currentPreview = preview
                        }
                    )
                }

                Column(
                    modifier = Modifier
                        .width(238.dp)
                        .fillMaxHeight()
                        .then(chromeModifier),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RollCircleIconButton(onClick = handleBack, size = 32.dp) {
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
                                FilmstripToggleChip(
                                    currentIndex = currentIndex,
                                    totalCount = photos.size,
                                    expanded = showFilmstrip,
                                    enabled = interactive,
                                    compact = true,
                                    onToggle = { showFilmstrip = !showFilmstrip }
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FrameButton(enabled = currentPreview?.bitmap != null && !isDownloading) {
                                currentPreview?.let { onFrame(currentShot, it, format) }
                            }
                            ShareButton(
                                enabled = canShare,
                                onClick = { actions.share(listOf(currentShot)) },
                                compact = true
                            )
                        }
                        RollFeedback(
                            progress = state.progress,
                            message = state.message,
                            onCancel = actions::cancel,
                            retryCount = state.retryCount,
                            onRetry = actions::retryTransfer,
                            onDismissRetry = actions::discardRetry,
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
                                    stepPage(-1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            RollIcons.ChevronLeft(color = RollPalette.Ink, size = 20.dp)
                        }

                        RollPrimaryPillButton(
                            text = saveLabel,
                            onClick = { actions.save(listOf(currentShot.id), format) },
                            enabled = !isDownloading,
                            loading = isSaving,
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
                                    stepPage(1)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            RollIcons.ChevronRight(color = RollPalette.Ink, size = 20.dp)
                        }
                    }
                }
            }
        } else {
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
                    .height(44.dp)
                    .then(chromeModifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = handleBack),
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

                    FilmstripToggleChip(
                        currentIndex = currentIndex,
                        totalCount = photos.size,
                        expanded = showFilmstrip,
                        enabled = interactive,
                        compact = false,
                        onToggle = { showFilmstrip = !showFilmstrip }
                    )
                }

                ShareButton(
                    enabled = canShare,
                    onClick = { actions.share(listOf(currentShot)) },
                    compact = true
                )
            }

            Spacer(modifier = Modifier.height(if (compactHeight) 10.dp else 16.dp))

            // 中央圆角大图画框：支持左右滑翻页 + 双指/双击缩放（仅当前停稳页拉取 preview，相邻页仅加载缩略图）
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = interactive && !zoomedIn,
                key = { idx -> photos.getOrNull(idx)?.let { "${state.session}_${it.id}" } ?: "${state.session}_$idx" },
                pageSpacing = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(heroFrameModifier)
            ) { pageIndex ->
                val shot = photos.getOrNull(pageIndex) ?: return@HorizontalPager
                val isCurrentPage = pageIndex == currentIndex
                val shouldLoadPreview = pageIndex == settledIndex
                ZoomablePhotoPage(
                    modifier = Modifier.graphicsLayer {
                        if (!reduceMotion) {
                            val distance = abs(pagerState.currentPage - pageIndex + pagerState.currentPageOffsetFraction)
                                .coerceAtMost(1f)
                            scaleY = 1f - distance * 0.055f
                            scaleX = scaleY
                        }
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
                    onTransformChange = { s, off ->
                        if (isCurrentPage) {
                            currentTransform.scale = s
                            currentTransform.offset = off
                        }
                    },
                    onResolved = { preview ->
                        if (isCurrentPage) currentPreview = preview
                    }
                )
            }

            Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 20.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(chromeModifier),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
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
                    retryCount = state.retryCount,
                    onRetry = actions::retryTransfer,
                    onDismissRetry = actions::discardRetry,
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
                                stepPage(-1)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        RollIcons.ChevronLeft(color = RollPalette.Ink, size = 22.dp)
                    }

                    RollPrimaryPillButton(
                        text = saveLabel,
                        onClick = { actions.save(listOf(currentShot.id), format) },
                        enabled = !isDownloading,
                        loading = isSaving,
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
                                stepPage(1)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        RollIcons.ChevronRight(color = RollPalette.Ink, size = 22.dp)
                    }
                }
            }
        }
        }

        val filmstripSidePad = if (maxWidth < 380.dp) 16.dp else 20.dp
        FilmstripOverlay(
            visible = showFilmstrip && interactive,
            shots = photos,
            currentIndex = currentIndex,
            session = state.session,
            cache = cache,
            actions = actions,
            isLandscape = isLandscape,
            availableHeight = maxHeight,
            onSelect = ::jumpToPage,
            onDismiss = { showFilmstrip = false },
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(
                    start = if (isLandscape) 12.dp else filmstripSidePad,
                    top = if (isLandscape) 8.dp else 60.dp,
                    // 横屏让出右侧控制列（238dp + 12dp 间距 + 12dp 右边距），贴大图顶部且绝不遮挡计数、信息与保存操作
                    end = if (isLandscape) 262.dp else filmstripSidePad
                )
        )

        if (canDrawHeroOverlay && heroBitmap != null) {
            HeroPhotoTransitionOverlay(
                bitmap = heroBitmap,
                progress = transitionProgress,
                viewerRootInRoot = { viewerRootHolder[0] },
                sourceRectInRoot = sourceRectInRoot,
                frameRectInRoot = { frameRectHolder[0] },
                sourceCornerDp = sourceCornerDp,
                returnTransform = returnTransform,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 仅在展开/返回转场期间挂载的单层精确裁剪过渡：
 * 在 p=0 严格贴合网格源矩形（与相册居中裁切满铺一致），在 p=1 严格对齐完整 Fit 原图（或放大态画框），
 * 全程等比无拉伸、无旋转、零位图复制、无纸白边。
 */
@Composable
private fun HeroPhotoTransitionOverlay(
    bitmap: Bitmap,
    progress: () -> Float,
    viewerRootInRoot: () -> Offset,
    sourceRectInRoot: () -> Rect?,
    frameRectInRoot: () -> Rect?,
    sourceCornerDp: () -> Dp,
    returnTransform: PageTransformSnapshot,
    modifier: Modifier = Modifier
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val clipShapePath = remember { Path() }
    val density = LocalDensity.current
    val dstCornerPx = with(density) { 18.dp.toPx() }
    val srcCornerPx = with(density) { sourceCornerDp().toPx() }

    Canvas(modifier = modifier) {
        val p = progress().coerceIn(0f, 1f)
        val srcRoot = sourceRectInRoot() ?: return@Canvas
        val dstRoot = frameRectInRoot() ?: return@Canvas
        if (srcRoot.width <= 1f || srcRoot.height <= 1f || dstRoot.width <= 1f || dstRoot.height <= 1f) return@Canvas
        val bw = image.width.toFloat()
        val bh = image.height.toFloat()
        if (bw <= 0f || bh <= 0f) return@Canvas

        val origin = viewerRootInRoot()
        val src = srcRoot.translate(-origin.x, -origin.y)
        val dst = dstRoot.translate(-origin.x, -origin.y)

        // 1× 下大图真实 ContentScale.Fit 显示矩形
        val aspect = bw / bh
        val fitW: Float
        val fitH: Float
        if (dst.width / dst.height >= aspect) {
            fitH = dst.height
            fitW = fitH * aspect
        } else {
            fitW = dst.width
            fitH = fitW / aspect
        }
        val fitRect = Rect(
            left = dst.center.x - fitW / 2f,
            top = dst.center.y - fitH / 2f,
            right = dst.center.x + fitW / 2f,
            bottom = dst.center.y + fitH / 2f
        )

        // p=0 处与相册居中 Cover 满铺一致的完整图像矩形
        val coverScale0 = maxOf(src.width / bw, src.height / bh)
        val imgW0 = bw * coverScale0
        val imgH0 = bh * coverScale0
        val imgAt0 = Rect(
            left = src.center.x - imgW0 / 2f,
            top = src.center.y - imgH0 / 2f,
            right = src.center.x + imgW0 / 2f,
            bottom = src.center.y + imgH0 / 2f
        )

        // p=1 处按当前是否放大分别对齐：1× 对齐完整 Fit，放大态对齐画框与当前缩放偏移
        val retScale = returnTransform.scale.coerceAtLeast(1f)
        val fromZoomed = retScale > 1.01f
        val endClip = if (fromZoomed) dst else fitRect
        val imgAt1 = if (fromZoomed) {
            val imgW1 = fitW * retScale
            val imgH1 = fitH * retScale
            val cx1 = dst.center.x + returnTransform.offset.x
            val cy1 = dst.center.y + returnTransform.offset.y
            Rect(cx1 - imgW1 / 2f, cy1 - imgH1 / 2f, cx1 + imgW1 / 2f, cy1 + imgH1 / 2f)
        } else {
            fitRect
        }

        val clipLeft = src.left + (endClip.left - src.left) * p
        val clipTop = src.top + (endClip.top - src.top) * p
        val clipRight = src.right + (endClip.right - src.right) * p
        val clipBottom = src.bottom + (endClip.bottom - src.bottom) * p
        val cornerPx = srcCornerPx + (dstCornerPx - srcCornerPx) * p

        val imgLeft = imgAt0.left + (imgAt1.left - imgAt0.left) * p
        val imgTop = imgAt0.top + (imgAt1.top - imgAt0.top) * p
        val imgRight = imgAt0.right + (imgAt1.right - imgAt0.right) * p
        val imgBottom = imgAt0.bottom + (imgAt1.bottom - imgAt0.bottom) * p
        val drawBounds = coverFloatBounds(imgLeft, imgTop, imgRight - imgLeft, imgBottom - imgTop)
        if (drawBounds.width <= 0 || drawBounds.height <= 0) return@Canvas

        clipShapePath.rewind()
        clipShapePath.addRoundRect(
            RoundRect(
                rect = Rect(clipLeft, clipTop, clipRight, clipBottom),
                cornerRadius = CornerRadius(cornerPx, cornerPx)
            )
        )
        clipPath(clipShapePath) {
            drawImage(
                image = image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(image.width, image.height),
                dstOffset = IntOffset(drawBounds.left, drawBounds.top),
                dstSize = IntSize(drawBounds.width, drawBounds.height),
                filterQuality = FilterQuality.Low
            )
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
    onTransformChange: (Float, Offset) -> Unit,
    onResolved: (Preview?) -> Unit,
    modifier: Modifier = Modifier
) {
    val photo = shot.cover
    val reduceMotion = LocalReduceMotion.current
    // 优先命中非紧凑高清缩略图缓存，避免 2/3 列相册点开大图首帧闪灰
    var thumbBitmap by remember(session, photo) {
        mutableStateOf(
            cache.getThumb(session, shot, dense = false)
                ?: cache.getThumb(session, shot, dense = true)
        )
    }
    var loadingThumb by remember(session, photo) {
        mutableStateOf(thumbBitmap == null)
    }
    val initialCachedPreview = remember(session, shot) { cache.getPreview(session, shot) }
    var previewState by remember(session, shot) {
        mutableStateOf(initialCachedPreview)
    }
    var loadingPreview by remember(session, shot) {
        mutableStateOf(false)
    }
    // 缩略图底层保持不透明，仅上层高清图短淡入，结束后卸载底层只画一张，杜绝双向 Crossfade 透白泛闪
    val hdAlpha = remember(session, shot) { Animatable(if (initialCachedPreview?.bitmap != null) 1f else 0f) }
    var keepUnderlayThumb by remember(session, shot) { mutableStateOf(initialCachedPreview?.bitmap == null) }

    var scale by remember(session, photo) { mutableFloatStateOf(1f) }
    var offset by remember(session, photo) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    fun updateTransform(nextScale: Float, nextOffset: Offset) {
        scale = nextScale
        offset = nextOffset
        if (isCurrentPage) onTransformChange(nextScale, nextOffset)
    }

    val zoomScope = rememberCoroutineScope()
    var zoomJob by remember { mutableStateOf<Job?>(null) }
    fun zoomTo(target: Float, tap: Offset = Offset.Zero) {
        zoomJob?.cancel()
        val startScale = scale
        val startOffset = offset
        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
        val finish = if (target <= 1.01f) {
            Offset.Zero
        } else {
            clampOffset((center - tap) * (target - 1f), target, boxSize)
        }
        if (reduceMotion) {
            updateTransform(target, finish)
            return
        }
        zoomJob = zoomScope.launch {
            animate(0f, 1f, animationSpec = tween(225)) { fraction, _ ->
                updateTransform(
                    startScale + (target - startScale) * fraction,
                    startOffset + (finish - startOffset) * fraction
                )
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
            onTransformChange(scale, offset)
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

    val previewBitmap = previewState?.bitmap
    LaunchedEffect(previewBitmap, reduceMotion) {
        if (previewBitmap == null) return@LaunchedEffect
        val baseThumb = thumbBitmap
        val sameProportion = baseThumb != null &&
            baseThumb !== previewBitmap &&
            baseThumb.width > 0 && baseThumb.height > 0 &&
            previewBitmap.width > 0 && previewBitmap.height > 0 &&
            run {
                val ta = baseThumb.width.toFloat() / baseThumb.height
                val pa = previewBitmap.width.toFloat() / previewBitmap.height
                abs(ta - pa) / maxOf(ta, pa, 0.01f) < 0.08f
            }
        if (keepUnderlayThumb && sameProportion && !reduceMotion && hdAlpha.value < 0.99f) {
            hdAlpha.snapTo(0f)
            hdAlpha.animateTo(1f, tween(115, easing = FastOutSlowInEasing))
        } else {
            hdAlpha.snapTo(1f)
        }
        keepUnderlayThumb = false
    }

    val displayBitmap = previewBitmap ?: thumbBitmap
    val previewBadge = when {
        displayBitmap == null -> ""
        previewBitmap == null -> "缩略图"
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
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val oldScale = scale
                            val newScale = (oldScale * zoomChange).coerceIn(1f, 4.5f)
                            if (newScale <= 1.01f) {
                                updateTransform(1f, Offset.Zero)
                            } else {
                                val ratio = newScale / oldScale
                                val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                                val focus = if (centroid != Offset.Unspecified) centroid - center else Offset.Zero
                                val nextOffset = offset * ratio + focus * (1f - ratio) + panChange
                                updateTransform(newScale, clampOffset(nextOffset, newScale, boxSize))
                            }
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1.02f && pointerCount == 1) {
                            val panChange = event.calculatePan()
                            if (panChange != Offset.Zero) {
                                updateTransform(scale, clampOffset(offset + panChange, scale, boxSize))
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (scale in 1.001f..1.05f) {
                        zoomTo(1f)
                    } else if (scale <= 1.001f && offset != Offset.Zero) {
                        updateTransform(1f, Offset.Zero)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (displayBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentAlignment = Alignment.Center
            ) {
                val underlay = if (previewBitmap == null || keepUnderlayThumb) thumbBitmap else null
                if (underlay != null) {
                    Image(
                        bitmap = remember(underlay) { underlay.asImageBitmap() },
                        contentDescription = if (previewBitmap == null) photo.name else null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(underlay.width.toFloat() / underlay.height.coerceAtLeast(1))
                            .clip(frameShape)
                    )
                }
                if (previewBitmap != null) {
                    val fadeOverUnderlay = underlay != null && keepUnderlayThumb
                    Image(
                        bitmap = remember(previewBitmap) { previewBitmap.asImageBitmap() },
                        contentDescription = photo.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(previewBitmap.width.toFloat() / previewBitmap.height.coerceAtLeast(1))
                            .then(
                                if (fadeOverUnderlay) Modifier.graphicsLayer { alpha = hdAlpha.value }
                                else Modifier
                            )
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
                    modifier = Modifier.size(24.dp).graphicsLayer(),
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
                        modifier = Modifier.size(10.dp).graphicsLayer(),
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
