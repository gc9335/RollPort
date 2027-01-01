package studio.rollport.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.rollport.LiveMode
import studio.rollport.Phase
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.StartTab
import studio.rollport.gridDensities
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val DensityPresetLabels = listOf("大图", "标准", "紧凑", "一览")
private val StartTabLabels = listOf("全部", "按月", "按日")

@Composable
internal fun RollSettingsScreen(
    state: RollState,
    actions: RollActions,
    album: AlbumNavigation,
    onBack: () -> Unit,
    onLocation: () -> Unit,
    onLocalFrame: () -> Unit,
    onDiagnostics: () -> Unit
) {
    val prefs = actions.preferences
    val reduceMotion = LocalReduceMotion.current
    val config = LocalConfiguration.current
    val compactHeight = config.screenHeightDp < 500
    val scrollState = rememberScrollState()
    val scrolled by remember { derivedStateOf { scrollState.value > 0 } }

    val connected = state.phase == Phase.READY
    val liveOn = state.liveMode != LiveMode.OFF || state.liveStarting
    val liveLabel = when {
        state.liveStarting -> "准备中"
        state.liveMode == LiveMode.JPG -> "JPG"
        state.liveMode == LiveMode.BOTH -> "JPG+NEF"
        else -> "关"
    }
    val busy = state.progress != null
    val canBackfill = state.catalogueReady && !state.listing && !busy && state.retryCount == 0
    val canChangeLocation = !busy && !liveOn
    val canRefresh = !state.listing && !busy

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RollPalette.Paper)
    ) {
        SettingsTopBar(
            scrolled = scrolled,
            compact = compactHeight,
            reduceMotion = reduceMotion,
            onBack = onBack
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxWidth()
                    .padding(
                        horizontal = 16.dp,
                        vertical = if (compactHeight) 10.dp else 14.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 14.dp else 18.dp)
            ) {
                if (connected) {
                    SettingsSection(title = "相机") {
                        MenuValueRow(
                            title = "边拍边传",
                            value = liveLabel,
                            active = liveOn,
                            icon = { LiveStreamGlyph(it) },
                            onClick = {
                                onBack()
                                album.liveDialogOpen = true
                            }
                        )
                        MenuRow(
                            title = "补存全部 NEF",
                            enabled = canBackfill,
                            icon = { NefBackfillGlyph(it) },
                            onClick = {
                                onBack()
                                album.nefDialogOpen = true
                            }
                        )
                        SettingsDivider()
                        MenuRow(
                            title = "刷新相册",
                            enabled = canRefresh,
                            icon = { RollIcons.Refresh(it, size = 18.dp) },
                            onClick = {
                                onBack()
                                actions.refresh()
                            }
                        )
                        MenuRow(
                            title = "本地照片加水印",
                            enabled = !busy,
                            icon = { RollIcons.SelectGrid(it, size = 18.dp) },
                            onClick = onLocalFrame
                        )
                    }
                }

                SettingsSection(title = "传输与保存") {
                    DefaultFormatRow(
                        value = prefs.defaultFormat,
                        onChange = { prefs.defaultFormat = it }
                    )
                    SettingsDivider()
                    MenuRow(
                        title = "保存位置",
                        enabled = canChangeLocation,
                        icon = { FolderGlyph(it) },
                        onClick = onLocation
                    )
                    MenuToggleRow(
                        title = "自动连接相机热点",
                        checked = prefs.autoConnect,
                        icon = { HotspotGlyph(it) },
                        onToggle = { prefs.autoConnect = it }
                    )
                    MenuToggleRow(
                        title = "传输时保持亮屏",
                        checked = prefs.keepAwake,
                        icon = { KeepAwakeGlyph(it) },
                        onToggle = { prefs.keepAwake = it }
                    )
                }

                SettingsSection(title = "相册显示") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SlidingTabs(
                            labels = AlbumLayout.entries.map { it.label },
                            active = album.layout.ordinal,
                            onSelect = { album.setLayoutMode(AlbumLayout.entries[it]) },
                            compact = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        DensityPresetStrip(
                            album = album,
                            reduceMotion = reduceMotion,
                            largeFont = config.fontScale >= 1.35f
                        )
                        StartTabPicker(
                            active = prefs.startTab,
                            onSelect = { prefs.startTab = it }
                        )
                    }
                    SettingsDivider()
                    MenuToggleRow(
                        title = "折叠连拍",
                        checked = album.foldBursts,
                        icon = { BurstFoldGlyph(it) },
                        onToggle = { album.foldBursts = it }
                    )
                    MenuToggleRow(
                        title = "右侧时间轴",
                        checked = prefs.showTimeline,
                        icon = { TimelineGlyph(it) },
                        onToggle = { prefs.showTimeline = it }
                    )
                    MenuToggleRow(
                        title = "大图预读 JPG 原片",
                        checked = prefs.prefetchJpeg,
                        icon = { PrefetchGlyph(it) },
                        onToggle = { prefs.prefetchJpeg = it }
                    )
                }

                SettingsSection(title = "手势与动效") {
                    MenuToggleRow(
                        title = "缩放振动",
                        checked = prefs.vibrate,
                        icon = { VibrateGlyph(it) },
                        onToggle = { prefs.vibrate = it }
                    )
                    MenuToggleRow(
                        title = "减少动态效果",
                        checked = prefs.reduceMotion,
                        icon = { ReduceMotionGlyph(it) },
                        onToggle = { prefs.reduceMotion = it }
                    )
                }

                SettingsSection(title = if (connected) "连接与诊断" else "诊断") {
                    MenuRow(
                        title = "连接日志",
                        icon = { RollIcons.Terminal(it, size = 18.dp) },
                        onClick = onDiagnostics
                    )
                    if (connected) {
                        SettingsDivider()
                        MenuRow(
                            title = "断开相机",
                            enabled = !busy,
                            danger = true,
                            icon = { RollIcons.Disconnect(it, size = 18.dp) },
                            onClick = {
                                onBack()
                                actions.disconnect()
                            }
                        )
                    }
                }

                Spacer(Modifier.height(if (compactHeight) 10.dp else 18.dp))
            }
        }
    }
}

@Composable
private fun SettingsTopBar(
    scrolled: Boolean,
    compact: Boolean,
    reduceMotion: Boolean,
    onBack: () -> Unit
) {
    val backTouch = remember { MutableInteractionSource() }
    val dividerColor by animateColorAsState(
        targetValue = if (scrolled) RollPalette.Border else Color.Transparent,
        animationSpec = if (reduceMotion) snap() else tween(140),
        label = "settings top divider"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(RollPalette.Paper)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (compact) 48.dp else 56.dp)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .pressFeedback(backTouch)
                    .semantics { contentDescription = "返回" }
                    .clickable(
                        interactionSource = backTouch,
                        indication = null,
                        role = Role.Button,
                        onClick = onBack
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(RollPalette.Surface)
                        .border(0.75.dp, RollPalette.Border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    RollIcons.ChevronLeft(RollPalette.Ink, size = 20.dp)
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "设置",
                color = RollPalette.Ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(dividerColor)
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            text = title,
            color = RollPalette.InkMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = RollPalette.Surface,
            border = BorderStroke(0.75.dp, RollPalette.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .height(0.75.dp)
            .background(RollPalette.Border.copy(alpha = 0.72f))
    )
}

@Composable
private fun DefaultFormatRow(
    value: studio.rollport.DownloadFormat,
    onChange: (studio.rollport.DownloadFormat) -> Unit
) {
    val fontScale = LocalConfiguration.current.fontScale
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        val inline = maxWidth >= 340.dp && fontScale <= 1.15f
        if (inline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RollIcons.Download(RollPalette.Ink, size = 18.dp)
                    Text(
                        text = "默认格式",
                        color = RollPalette.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FormatChoice(
                    value = value,
                    onChange = onChange
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RollIcons.Download(RollPalette.Ink, size = 18.dp)
                    Text(
                        text = "默认格式",
                        color = RollPalette.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FormatChoice(
                    value = value,
                    onChange = onChange,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DensityPresetStrip(
    album: AlbumNavigation,
    reduceMotion: Boolean,
    largeFont: Boolean
) {
    if (largeFont) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DensityPresetTile(0, album, reduceMotion, Modifier.weight(1f))
                DensityPresetTile(1, album, reduceMotion, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DensityPresetTile(2, album, reduceMotion, Modifier.weight(1f))
                DensityPresetTile(3, album, reduceMotion, Modifier.weight(1f))
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DensityPresetLabels.indices.forEach { idx ->
                DensityPresetTile(idx, album, reduceMotion, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DensityPresetTile(
    idx: Int,
    album: AlbumNavigation,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val targetCols = gridDensities[idx]
    val active = abs(album.density - targetCols.toFloat()) < 0.18f
    val touch = remember { MutableInteractionSource() }
    val fill by animateColorAsState(
        targetValue = if (active) RollPalette.AccentSoft else RollPalette.Paper,
        animationSpec = if (reduceMotion) snap() else tween(140),
        label = "settings density preset"
    )
    val tint by animateColorAsState(
        targetValue = if (active) RollPalette.Accent else RollPalette.InkSecondary,
        animationSpec = if (reduceMotion) snap() else tween(140),
        label = "settings density tint"
    )
    Column(
        modifier = modifier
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
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        DensityGlyph(idx, tint)
        Text(
            text = DensityPresetLabels[idx],
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StartTabPicker(
    active: StartTab,
    onSelect: (StartTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "默认视图",
                color = RollPalette.Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "下次打开相册",
                color = RollPalette.InkMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SlidingTabs(
            labels = StartTabLabels,
            active = active.ordinal,
            onSelect = { onSelect(StartTab.entries[it]) },
            compact = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HotspotGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.55.dp.toPx()
        val cx = w * 0.5f
        val cy = h * 0.74f
        val stroke = Stroke(width = s, cap = StrokeCap.Round)
        drawCircle(color = color, radius = w * 0.085f, center = Offset(cx, cy))
        val r1 = w * 0.25f
        drawArc(
            color = color,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - r1, cy - r1),
            size = Size(r1 * 2f, r1 * 2f),
            style = stroke
        )
        val r2 = w * 0.45f
        drawArc(
            color = color,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - r2, cy - r2),
            size = Size(r2 * 2f, r2 * 2f),
            style = stroke
        )
    }
}

@Composable
private fun KeepAwakeGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.5.dp.toPx()
        val cx = w * 0.5f
        val cy = h * 0.5f
        drawCircle(
            color = color,
            radius = w * 0.18f,
            center = Offset(cx, cy),
            style = Stroke(width = s)
        )
        val inner = w * 0.31f
        val outer = w * 0.42f
        for (i in 0 until 8) {
            val angle = i * (PI / 4.0)
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(cx + dx * inner, cy + dy * inner),
                end = Offset(cx + dx * outer, cy + dy * outer),
                strokeWidth = s,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun TimelineGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.55.dp.toPx()
        drawLine(
            color = color,
            start = Offset(w * 0.16f, h * 0.30f),
            end = Offset(w * 0.54f, h * 0.30f),
            strokeWidth = s,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.16f, h * 0.50f),
            end = Offset(w * 0.44f, h * 0.50f),
            strokeWidth = s,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.16f, h * 0.70f),
            end = Offset(w * 0.50f, h * 0.70f),
            strokeWidth = s,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color.copy(alpha = 0.48f),
            start = Offset(w * 0.77f, h * 0.18f),
            end = Offset(w * 0.77f, h * 0.82f),
            strokeWidth = s,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = color,
            radius = w * 0.10f,
            center = Offset(w * 0.77f, h * 0.46f)
        )
    }
}

@Composable
private fun PrefetchGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.55.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.21f),
            size = Size(w * 0.72f, h * 0.58f),
            cornerRadius = CornerRadius(2.4.dp.toPx()),
            style = Stroke(width = s)
        )
        drawCircle(
            color = color,
            radius = w * 0.055f,
            center = Offset(w * 0.33f, h * 0.37f)
        )
        val mountain = Path().apply {
            moveTo(w * 0.22f, h * 0.68f)
            lineTo(w * 0.42f, h * 0.47f)
            lineTo(w * 0.54f, h * 0.59f)
            lineTo(w * 0.64f, h * 0.49f)
            lineTo(w * 0.78f, h * 0.68f)
        }
        drawPath(
            path = mountain,
            color = color,
            style = Stroke(width = s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun VibrateGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.55.dp.toPx()
        val stroke = Stroke(width = s, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.34f, h * 0.18f),
            size = Size(w * 0.32f, h * 0.64f),
            cornerRadius = CornerRadius(2.2.dp.toPx()),
            style = stroke
        )
        val leftWave = Path().apply {
            moveTo(w * 0.21f, h * 0.30f)
            quadraticBezierTo(w * 0.11f, h * 0.50f, w * 0.21f, h * 0.70f)
        }
        val rightWave = Path().apply {
            moveTo(w * 0.79f, h * 0.30f)
            quadraticBezierTo(w * 0.89f, h * 0.50f, w * 0.79f, h * 0.70f)
        }
        drawPath(leftWave, color = color, style = stroke)
        drawPath(rightWave, color = color, style = stroke)
    }
}

@Composable
private fun ReduceMotionGlyph(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.55.dp.toPx()
        val r = w * 0.24f
        val cy = h * 0.5f
        val stroke = Stroke(width = s, cap = StrokeCap.Round)
        drawArc(
            color = color.copy(alpha = 0.28f),
            startAngle = 120f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(w * 0.30f - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = stroke
        )
        drawArc(
            color = color.copy(alpha = 0.55f),
            startAngle = 115f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = Offset(w * 0.46f - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = stroke
        )
        drawCircle(
            color = color,
            radius = r,
            center = Offset(w * 0.62f, cy),
            style = stroke
        )
    }
}
