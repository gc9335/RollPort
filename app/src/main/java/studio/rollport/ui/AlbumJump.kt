package studio.rollport.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.rollport.PhotoDay
import studio.rollport.PhotoMonth
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.dayAt

@Composable
internal fun MonthHeading(
    months: List<PhotoMonth>, state: RollState, album: AlbumNavigation,
    cache: RollMediaCache, actions: RollActions, selecting: Boolean, select: () -> Unit
) {
    val index = months.indexOfFirst { it.month == album.month }.coerceAtLeast(0)
    val month = months[index].month
    var picking by remember { mutableStateOf(false) }
    val cfg = LocalConfiguration.current
    val compact = cfg.screenWidthDp > cfg.screenHeightDp && cfg.screenHeightDp < 500
    val pickerMaxH = (cfg.screenHeightDp - 110).coerceIn(150, 410).dp
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, bottom = if (compact) 3.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = if (compact) 32.dp else 40.dp).clip(CircleShape)
                .clickable(enabled = !selecting, role = Role.Button) { picking = true }
                .semantics { contentDescription = "选择月份" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedContent(month, transitionSpec = {
                fadeIn(tween(150)).togetherWith(fadeOut(tween(100)))
            }, label = "month") { date ->
                Text(
                    if (date != null) "${date.year}年${date.monthValue}月" else "日期未知",
                    color = RollPalette.Ink, fontSize = if (compact) 15.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
            if (!selecting) RollIcons.ChevronRight(
                RollPalette.InkSecondary,
                Modifier.padding(start = 5.dp).graphicsLayer { rotationZ = 90f },
                size = 14.dp
            )
        }
        if (!selecting) {
            val btnSize = if (compact) 30.dp else 34.dp
            RollCircleIconButton(
                onClick = { album.chooseMonth(months[index + 1].month) },
                enabled = index < months.lastIndex, size = btnSize,
                modifier = Modifier.semantics { contentDescription = "上个拍摄月" }
            ) {
                RollIcons.ChevronLeft(RollPalette.Ink, size = 16.dp)
            }
            RollCircleIconButton(
                onClick = { album.chooseMonth(months[index - 1].month) },
                enabled = index > 0, size = btnSize,
                modifier = Modifier.semantics { contentDescription = "下个拍摄月" }
            ) {
                RollIcons.ChevronRight(RollPalette.Ink, size = 16.dp)
            }
            SelectGroup("本月", false, select)
        }
    }
    if (picking) {
        AlbumPicker("选择月份", { picking = false }) {
            LazyVerticalGrid(
                GridCells.Fixed(if (compact) 3 else 2),
                state = rememberLazyGridState(initialFirstVisibleItemIndex = index),
                modifier = Modifier.heightIn(max = pickerMaxH),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(months, key = { it.month?.toString() ?: "unknown" }) { group ->
                    MonthCover(group.month?.atDay(1), group.photos, state.session, cache, actions) {
                        picking = false
                        album.chooseMonth(group.month)
                    }
                }
            }
        }
    }
}

private fun PhotoDay.title() =
    date?.let { "${it.year}年${it.monthValue}月${it.dayOfMonth}日" } ?: "日期未知"

@Composable
internal fun DayScrubber(
    grid: LazyGridState,
    days: List<PhotoDay>,
    railState: EdgeRailState,
    onSeekDay: (Int) -> Unit,
    chosenDay: Int?,
    modifier: Modifier = Modifier
) {
    var picking by remember { mutableStateOf(false) }

    // 普通滚动中通过 snapshotFlow 异步收起倒计时旧浮签，不把 isScrollInProgress 订阅到组合层
    LaunchedEffect(grid, railState) {
        snapshotFlow { grid.isScrollInProgress }.collect { moving ->
            if (moving && !railState.dragging && railState.visible) {
                railState.visible = false
            }
        }
    }

    // 仅在时间条可见、拖拽或日期弹窗打开时跟踪网格首项日期，日常滚动 0 次触发重组
    val visible by remember(grid, days, railState) {
        derivedStateOf {
            if (!railState.visible && !railState.dragging && !picking) {
                0
            } else if (grid.canScrollBackward && !grid.canScrollForward) {
                days.lastIndex
            } else {
                days.dayAt(grid.firstVisibleItemIndex)
            }
        }
    }
    val current = (chosenDay ?: visible).coerceIn(0, days.lastIndex)

    AlbumDateRail(
        count = days.size,
        current = current,
        label = if (railState.visible || railState.dragging) days[current].title() else "",
        scrolling = false,
        onSeek = onSeekDay,
        onPickDate = { picking = true },
        railState = railState,
        modifier = modifier
    )
    if (picking) {
        val listMaxH = (LocalConfiguration.current.screenHeightDp - 110).coerceIn(140, 375).dp
        AlbumPicker("跳到拍摄日", { picking = false }) {
            LazyColumn(
                Modifier.heightIn(max = listMaxH),
                state = rememberLazyListState((current - 2).coerceAtLeast(0))
            ) {
                itemsIndexed(days, key = { _, day -> day.date?.toString() ?: "unknown" }) { index, day ->
                    val active = current == index
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .then(if (active) Modifier.background(RollPalette.AccentSoft) else Modifier)
                            .clickable(role = Role.Button) { picking = false; onSeekDay(index) }
                            .padding(horizontal = 13.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            day.title(), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = if (active) RollPalette.Accent else RollPalette.Ink
                        )
                        Text("${day.shots.size} 张", fontSize = 12.sp, color = RollPalette.InkSecondary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberDaySeekController(
    grid: LazyGridState,
    days: List<PhotoDay>,
    album: AlbumNavigation
): Pair<Int?, (Int) -> Unit> {
    var chosen by remember(grid, days) { mutableStateOf<Int?>(null) }
    LaunchedEffect(grid) {
        grid.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                chosen = null
                album.lastSelectedDate = null
            }
        }
    }
    val scope = rememberCoroutineScope()
    var seekJob by remember { mutableStateOf<Job?>(null) }
    val seek: (Int) -> Unit = { day ->
        val group = days.getOrNull(day)
        if (group != null) {
            chosen = day
            album.markFocusedDate(group.date)
            seekJob?.cancel()
            seekJob = scope.launch { grid.scrollToItem(group.index) }
        }
    }
    return chosen to seek
}

@Composable
private fun AlbumPicker(title: String, close: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(25.dp), color = RollPalette.Paper,
            border = BorderStroke(0.8.dp, RollPalette.Border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 440.dp)
                .padding(vertical = 10.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), color = RollPalette.Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    RollCircleIconButton(close, Modifier.semantics { contentDescription = "关闭" }, size = 33.dp) {
                        RollIcons.Close(RollPalette.Ink, size = 15.dp)
                    }
                }
                content()
            }
        }
    }
}
