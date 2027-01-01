package studio.rollport.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.rollport.AlbumFilter
import studio.rollport.FileFilter
import studio.rollport.SaveFilter
import studio.rollport.Shot

private val SaveOptions = listOf(
    SaveFilter.UNSAVED to "未保存",
    SaveFilter.PARTIAL to "部分保存",
    SaveFilter.SAVED to "已存齐"
)

private val FormatOptions = listOf(
    FileFilter.JPEG to "仅 JPG",
    FileFilter.PAIR to "JPG + NEF",
    FileFilter.RAW to "仅 NEF"
)

@Composable
internal fun SearchButton(active: Boolean, onClick: () -> Unit) {
    RollCircleIconButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = "搜索与筛选" },
        size = 40.dp,
        active = active,
        showDot = false
    ) {
        SearchGlyph(
            color = if (active) RollPalette.OnDark else RollPalette.Ink,
            size = 18.dp
        )
    }
}

@Composable
internal fun FilterSummary(
    filter: AlbumFilter,
    count: Int,
    onEdit: () -> Unit,
    onClear: () -> Unit
) {
    if (!filter.active) return
    val summary = remember(filter) {
        buildList {
            filter.text.trim().takeIf { it.isNotEmpty() }?.let { add("“$it”") }
            SaveOptions.firstOrNull { it.first == filter.status }?.second?.let(::add)
            FormatOptions.firstOrNull { it.first == filter.format }?.second?.let(::add)
        }.joinToString(" · ").ifEmpty { "已筛选" }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(RollPalette.Surface)
            .border(0.8.dp, RollPalette.Border, RoundedCornerShape(14.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onEdit)
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SearchGlyph(color = RollPalette.Accent, size = 14.dp)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = RollPalette.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Text(
                text = "$count 张",
                style = MaterialTheme.typography.labelMedium,
                color = RollPalette.InkSecondary,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClear)
                .semantics { contentDescription = "清除筛选" },
            contentAlignment = Alignment.Center
        ) {
            CloseGlyph(color = RollPalette.InkMuted, size = 11.dp)
        }
    }
}

@Composable
internal fun AlbumSearchDialog(
    initial: AlbumFilter,
    shots: List<Shot>,
    saved: Set<Long>,
    onApply: (AlbumFilter) -> Unit,
    onDismiss: () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val keyboard = LocalSoftwareKeyboardController.current
    var draft by remember(initial) { mutableStateOf(initial) }
    val trimmedText = draft.text.trim()
    var debouncedText by remember(initial) { mutableStateOf(initial.text.trim()) }
    var matchCount by remember(initial) {
        mutableStateOf(if (!initial.active || shots.isEmpty()) shots.size else null)
    }
    val enter = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val countTransition = remember(initial) { Animatable(1f) }

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            enter.snapTo(1f)
            countTransition.snapTo(1f)
        } else if (enter.value < 1f) {
            enter.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            )
        }
    }

    LaunchedEffect(initial, trimmedText) {
        if (trimmedText == debouncedText) return@LaunchedEffect
        if (trimmedText.isNotEmpty()) delay(100L)
        debouncedText = trimmedText
    }

    val queryFilter = draft.copy(text = if (trimmedText.isEmpty()) "" else debouncedText)
    val latestFilter = rememberUpdatedState(queryFilter)
    val latestShots = rememberUpdatedState(shots)
    val latestSaved = rememberUpdatedState(saved)
    val latestReduceMotion = rememberUpdatedState(reduceMotion)

    LaunchedEffect(initial) {
        var previousFilter = queryFilter
        var previousCount = matchCount
        var countAnimJob: Job? = null
        snapshotFlow { Triple(latestFilter.value, latestShots.value, latestSaved.value) }
            .conflate()
            .collect { (filter, currentShots, currentSaved) ->
                val count = if (!filter.active) {
                    currentShots.size
                } else {
                    withContext(Dispatchers.Default) {
                        filter.apply(currentShots, currentSaved).size
                    }
                }
                val animate = !latestReduceMotion.value &&
                    (previousCount == null || (count != previousCount && filter != previousFilter))
                previousFilter = filter
                previousCount = count
                if (animate) {
                    countAnimJob?.cancel()
                    countTransition.snapTo(0f)
                    matchCount = count
                    countAnimJob = launch {
                        countTransition.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
                        )
                    }
                } else {
                    matchCount = count
                }
            }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .imePadding()
                .graphicsLayer {
                    val p = enter.value
                    alpha = p
                    translationY = (1f - p) * 14.dp.toPx()
                },
            shape = RoundedCornerShape(22.dp),
            color = RollPalette.Paper,
            border = BorderStroke(0.8.dp, RollPalette.Border),
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "搜索与筛选",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = RollPalette.Ink
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .semantics { contentDescription = "关闭" },
                        contentAlignment = Alignment.Center
                    ) {
                        CloseGlyph(color = RollPalette.InkSecondary, size = 12.dp)
                    }
                }

                SearchInput(
                    value = draft.text,
                    onValueChange = { draft = draft.copy(text = it) },
                    onSearch = {
                        keyboard?.hide()
                        onApply(draft)
                    }
                )

                FilterGroup(
                    title = "保存状态",
                    options = SaveOptions,
                    selected = draft.status,
                    reduceMotion = reduceMotion,
                    onSelect = { opt ->
                        draft = draft.copy(status = if (draft.status == opt) SaveFilter.ANY else opt)
                    }
                )

                FilterGroup(
                    title = "格式",
                    options = FormatOptions,
                    selected = draft.format,
                    reduceMotion = reduceMotion,
                    onSelect = { opt ->
                        draft = draft.copy(format = if (draft.format == opt) FileFilter.ANY else opt)
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clip(CircleShape)
                            .background(RollPalette.SurfaceSubtle)
                            .border(0.8.dp, RollPalette.Border, CircleShape)
                            .alpha(if (draft.active) 1f else 0.42f)
                            .clickable(enabled = draft.active, role = Role.Button) {
                                draft = AlbumFilter()
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "重置",
                            style = MaterialTheme.typography.labelLarge,
                            color = RollPalette.Ink
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .clip(CircleShape)
                            .background(RollPalette.Ink)
                            .clickable(role = Role.Button) {
                                keyboard?.hide()
                                onApply(draft)
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = matchCount?.let { "查看 $it 张" } ?: "查看",
                            modifier = Modifier.graphicsLayer {
                                val p = countTransition.value
                                alpha = p
                                translationY = (1f - p) * 4.dp.toPx()
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = RollPalette.OnDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchInput(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = RollPalette.Ink),
        cursorBrush = SolidColor(RollPalette.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(RollPalette.SurfaceSubtle)
                    .border(0.8.dp, RollPalette.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchGlyph(color = RollPalette.InkMuted, size = 15.dp)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜索文件名或日期",
                            style = MaterialTheme.typography.bodyMedium,
                            color = RollPalette.InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
                if (value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onValueChange("") }
                            .semantics { contentDescription = "清空搜索" },
                        contentAlignment = Alignment.Center
                    ) {
                        CloseGlyph(color = RollPalette.InkMuted, size = 10.dp)
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FilterGroup(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    reduceMotion: Boolean,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = RollPalette.InkSecondary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (option, label) ->
                FilterPill(
                    label = label,
                    isSelected = option == selected,
                    reduceMotion = reduceMotion,
                    onClick = { onSelect(option) }
                )
            }
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    isSelected: Boolean,
    reduceMotion: Boolean,
    onClick: () -> Unit
) {
    val spec = if (reduceMotion) snap<Color>() else tween<Color>(durationMillis = 160)
    val bg by animateColorAsState(
        targetValue = if (isSelected) RollPalette.AccentSoft else RollPalette.Surface,
        animationSpec = spec,
        label = "pillBg"
    )
    val border by animateColorAsState(
        targetValue = if (isSelected) RollPalette.Accent else RollPalette.Border,
        animationSpec = spec,
        label = "pillBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) RollPalette.Accent else RollPalette.InkSecondary,
        animationSpec = spec,
        label = "pillText"
    )
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(0.9.dp, border, CircleShape)
            .semantics { selected = isSelected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
            ),
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun SearchGlyph(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        val radius = this.size.minDimension * 0.31f
        val center = Offset(this.size.width * 0.43f, this.size.height * 0.43f)
        drawCircle(color = color, radius = radius, center = center, style = stroke)
        val start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f)
        val end = Offset(this.size.width * 0.87f, this.size.height * 0.87f)
        drawLine(color = color, start = start, end = end, strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
private fun CloseGlyph(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val width = 1.5.dp.toPx()
        val pad = this.size.minDimension * 0.14f
        drawLine(
            color = color,
            start = Offset(pad, pad),
            end = Offset(this.size.width - pad, this.size.height - pad),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(this.size.width - pad, pad),
            end = Offset(pad, this.size.height - pad),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
    }
}
