package studio.rollport.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import studio.rollport.LiveMode
import studio.rollport.NefPlan
import studio.rollport.RollActions
import studio.rollport.RollState

private val LIVE_MODES = listOf(LiveMode.OFF, LiveMode.JPG, LiveMode.BOTH)
private val LIVE_LABELS = listOf("关", "JPG", "JPG + NEF")

@Composable
internal fun LiveImportDialog(
    state: RollState,
    actions: RollActions,
    onDismiss: () -> Unit
) {
    var selected by remember {
        mutableStateOf(
            if (state.liveMode == LiveMode.OFF && !state.liveStarting) LiveMode.JPG else state.liveMode
        )
    }
    var submitted by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current

    val activeOrStarting = state.liveMode != LiveMode.OFF || state.liveStarting
    val blockReason = when {
        state.liveStarting -> "边拍边传正在准备，请稍候"
        !state.catalogueReady || state.listing -> "目录尚未读取完成，暂不可开启"
        state.progress != null -> "正在传输照片，暂不可开启"
        state.retryCount > 0 -> "还有文件未保存，暂不可开启"
        else -> null
    }

    val targetMode = when {
        selected == LiveMode.OFF -> LiveMode.OFF
        activeOrStarting && selected == state.liveMode -> LiveMode.OFF
        else -> selected
    }
    val stopping = targetMode == LiveMode.OFF
    val canConfirm = !submitted && when {
        stopping -> activeOrStarting
        else -> blockReason == null
    }
    val confirmLabel = when {
        stopping && activeOrStarting -> "停止边拍边传"
        stopping -> "请选择模式"
        activeOrStarting -> "切换模式"
        else -> "开始接收"
    }
    val statusText = when {
        state.liveStarting -> "准备中"
        state.liveMode == LiveMode.JPG -> "当前：JPG"
        state.liveMode == LiveMode.BOTH -> "当前：JPG + NEF"
        else -> "当前：关"
    }

    RollPaperDialog(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "边拍边传",
                color = RollPalette.Ink,
                fontFamily = RollSans,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = statusText,
                color = if (activeOrStarting) RollPalette.Accent else RollPalette.InkSecondary,
                fontFamily = RollSans,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }

        SlidingTabs(
            labels = LIVE_LABELS,
            active = LIVE_MODES.indexOf(selected).coerceAtLeast(0),
            onSelect = { selected = LIVE_MODES[it] },
            compact = true,
            modifier = Modifier.fillMaxWidth()
        )

        val bothFocused = selected == LiveMode.BOTH
        val bothInk by animateColorAsState(
            targetValue = if (bothFocused) RollPalette.Ink else RollPalette.InkSecondary,
            animationSpec = if (reduceMotion) snap() else tween(140),
            label = "both note ink"
        )
        val bothDot by animateColorAsState(
            targetValue = if (bothFocused) RollPalette.Accent else RollPalette.InkMuted,
            animationSpec = if (reduceMotion) snap() else tween(140),
            label = "both note dot"
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = RollPalette.Paper,
            border = BorderStroke(0.75.dp, RollPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                NoteBullet("仅本次会话生效，只接收开启后新增照片。", RollPalette.InkSecondary, RollPalette.InkMuted)
                NoteBullet("JPG + NEF 每批先收完 JPG，再依次补齐同批全部 NEF。", bothInk, bothDot)
            }
        }

        if (!stopping && blockReason != null) {
            Text(
                text = blockReason,
                color = RollPalette.Accent,
                fontFamily = RollSans,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DialogSecondaryButton(
                label = "取消",
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            )
            DialogPrimaryButton(
                label = confirmLabel,
                enabled = canConfirm,
                onClick = {
                    if (submitted) return@DialogPrimaryButton
                    if (targetMode != LiveMode.OFF && blockReason != null) return@DialogPrimaryButton
                    if (targetMode == LiveMode.OFF && !activeOrStarting) return@DialogPrimaryButton
                    submitted = true
                    actions.setLiveMode(targetMode)
                    onDismiss()
                },
                modifier = Modifier.weight(1.25f)
            )
        }
    }
}

private sealed interface NefPlanUi {
    data object Loading : NefPlanUi
    data class Ready(val plan: NefPlan) : NefPlanUi
    data class Failed(val message: String) : NefPlanUi
}

@Composable
internal fun NefBackfillDialog(
    state: RollState,
    actions: RollActions,
    onDismiss: () -> Unit
) {
    var ui by remember { mutableStateOf<NefPlanUi>(NefPlanUi.Loading) }
    var dismissed by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current

    DisposableEffect(Unit) {
        onDispose { dismissed = true }
    }

    LaunchedEffect(actions) {
        ui = NefPlanUi.Loading
        val next = try {
            NefPlanUi.Ready(actions.planAllNef())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            NefPlanUi.Failed(t.message?.takeIf { it.isNotBlank() } ?: "核对全卡 NEF 失败，请稍后重试")
        }
        if (!dismissed) {
            ui = next
        }
    }

    val close: () -> Unit = {
        dismissed = true
        onDismiss()
    }
    val busy = state.progress != null || state.listing || !state.catalogueReady || state.retryCount > 0

    RollPaperDialog(onDismiss = close) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "补存全部 NEF",
                color = RollPalette.Ink,
                fontFamily = RollSans,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = "按整张存储卡核对，不受筛选与连拍折叠影响，仅补存缺少的 NEF。",
                color = RollPalette.InkSecondary,
                fontFamily = RollSans,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = RollPalette.Paper,
            border = BorderStroke(0.75.dp, RollPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            when (val current = ui) {
                NefPlanUi.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (reduceMotion) {
                            Box(Modifier.size(8.dp).background(RollPalette.Accent, CircleShape))
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 1.8.dp,
                                color = RollPalette.Accent
                            )
                        }
                        Text(
                            text = "正在核对全卡缺少的 NEF…",
                            color = RollPalette.InkSecondary,
                            fontFamily = RollSans,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                is NefPlanUi.Ready -> {
                    val plan = current.plan
                    val missing = plan.count.coerceAtLeast(0)
                    val total = plan.total.coerceAtLeast(0)
                    val bytes = plan.bytes.coerceAtLeast(0L)
                    val destination = plan.destination.ifBlank { "默认保存位置" }

                    if (missing == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "无需补存",
                                color = RollPalette.Ink,
                                fontFamily = RollSans,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (total > 0) "全卡共 $total 张 NEF，已全部保存到当前目录。" else "当前存储卡内未发现可补存的 NEF。",
                                color = RollPalette.InkSecondary,
                                fontFamily = RollSans,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                            Text(
                                text = destination,
                                color = RollPalette.InkMuted,
                                fontFamily = RollSans,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlanMetricRow(
                                label = "待补数量",
                                value = if (total > missing) "$missing / $total 张" else "$missing 张",
                                emphasize = true
                            )
                            PlanMetricRow(
                                label = "合计大小",
                                value = formatBytes(bytes)
                            )
                            PlanMetricRow(
                                label = "保存位置",
                                value = destination,
                                maxLines = 2
                            )
                        }
                    }
                }

                is NefPlanUi.Failed -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "未能完成核对",
                            color = RollPalette.Error,
                            fontFamily = RollSans,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = current.message,
                            color = RollPalette.InkSecondary,
                            fontFamily = RollSans,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        val readyPlan = (ui as? NefPlanUi.Ready)?.plan
        val hasMissing = readyPlan != null && readyPlan.count > 0
        if (hasMissing && busy) {
            Text(
                text = "当前有传输或目录任务进行中，暂不可开始补存",
                color = RollPalette.Accent,
                fontFamily = RollSans,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        if (ui is NefPlanUi.Loading || hasMissing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DialogSecondaryButton(
                    label = "取消",
                    onClick = close,
                    modifier = Modifier.weight(1f)
                )
                DialogPrimaryButton(
                    label = "开始补存",
                    enabled = hasMissing && !busy && !confirmed && !dismissed,
                    onClick = {
                        val plan = readyPlan ?: return@DialogPrimaryButton
                        if (dismissed || confirmed || busy || plan.count <= 0) return@DialogPrimaryButton
                        confirmed = true
                        dismissed = true
                        actions.saveAllNef(plan)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.25f)
                )
            }
        } else {
            DialogPrimaryButton(
                label = "关闭",
                enabled = true,
                onClick = close,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun RollPaperDialog(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val maxDialogH = (LocalConfiguration.current.screenHeightDp.dp - 32.dp).coerceAtLeast(220.dp)
    val arrival = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) arrival.snapTo(1f) else arrival.animateTo(1f, tween(150))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = RollPalette.Surface,
            border = BorderStroke(0.75.dp, RollPalette.Border),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 380.dp)
                .heightIn(max = maxDialogH)
                .graphicsLayer {
                    val v = arrival.value.coerceIn(0f, 1f)
                    alpha = v
                    val scale = 0.96f + v * 0.04f
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

@Composable
private fun NoteBullet(text: String, ink: Color, dot: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(4.5.dp)
                .background(dot, CircleShape)
        )
        Text(
            text = text,
            color = ink,
            fontFamily = RollSans,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PlanMetricRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
    maxLines: Int = 1
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = RollPalette.InkSecondary,
            fontFamily = RollSans,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            color = if (emphasize) RollPalette.Accent else RollPalette.Ink,
            fontFamily = RollSans,
            fontSize = 13.sp,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DialogPrimaryButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) RollPalette.Ink else RollPalette.Border,
        contentColor = if (enabled) RollPalette.OnDark else RollPalette.InkMuted,
        modifier = modifier.heightIn(min = 42.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = RollSans,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DialogSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = RollPalette.Paper,
        contentColor = RollPalette.Ink,
        border = BorderStroke(0.75.dp, RollPalette.Border),
        modifier = modifier.heightIn(min = 42.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = RollSans,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
