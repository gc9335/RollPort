package studio.rollport.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import studio.rollport.Link
import studio.rollport.Phase
import studio.rollport.RollActions
import studio.rollport.RollState
import studio.rollport.WifiMode

@Composable
internal fun ConnectScreen(
    state: RollState,
    actions: RollActions,
    onOpenDiagnostics: () -> Unit,
    onLocation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualIp by rememberSaveable(state.wifiMode) { mutableStateOf("") }
    var showIpField by rememberSaveable(state.wifiMode) { mutableStateOf(false) }
    var bodyPickerOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val editingAddress = state.link == Link.WIFI && showIpField

    val isConnecting = state.phase == Phase.CONNECTING
    val isError = state.phase == Phase.ERROR
    val cameraTitle = state.body.displayName

    androidx.compose.runtime.LaunchedEffect(isConnecting) {
        if (isConnecting && bodyPickerOpen) bodyPickerOpen = false
    }

    val triggerConnect: () -> Unit = {
        focus.clearFocus()
        if (!isConnecting) {
            if (state.link == Link.WIFI) {
                actions.connect(manualIp.trim())
            } else {
                actions.connect()
            }
        }
    }

    var drag by remember { mutableFloatStateOf(0f) }
    val follow = animateFloatAsState(drag, spring(0.92f, 900f), label = "link drag")
    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(RollPalette.Paper)
            .pointerInput(state.link) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragCancel = { drag = 0f },
                    onHorizontalDrag = { change, distance ->
                        change.consume()
                        drag = (drag - distance / size.width.coerceAtLeast(1)).coerceIn(-1f, 1f)
                    },
                    onDragEnd = {
                        val shift = when {
                            drag > 0.115f -> 1
                            drag < -0.115f -> -1
                            else -> 0
                        }
                        drag = 0f
                        if (shift != 0) Link.entries.getOrNull(state.link.ordinal + shift)?.let(actions::choose)
                    }
                )
            }
    ) {
        val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
        val compact = maxHeight < 650.dp
        val logoSize = if (isLandscape) 30.sp else if (maxWidth < 340.dp) 35.sp else 42.sp
        val pad = if (maxWidth < 380.dp || isLandscape) 18.dp else 24.dp
        val label = when {
            isConnecting && state.link == Link.BLE -> if (state.nearby.isEmpty()) "扫描中…" else "检测中…"
            isConnecting -> "连接中…"
            state.link == Link.BLE -> if (isError) "重新扫描" else "扫描相机"
            isError -> "重试连接"
            else -> "连接相机"
        }

        if (isLandscape) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RollPortWordmark(fontSize = logoSize)
                        StatusBadgeLine(phase = state.phase, link = state.link)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (isError) RollCircleIconButton(onClick = triggerConnect, enabled = !isConnecting, size = 34.dp) {
                            RollIcons.Refresh(color = RollPalette.Ink, size = 16.dp)
                        }
                        Box {
                            var menu by remember { mutableStateOf(false) }
                            RollCircleIconButton(
                                onClick = { menu = true },
                                size = 34.dp,
                                modifier = Modifier.semantics { contentDescription = "更多选项" }
                            ) {
                                Canvas(Modifier.size(18.dp)) {
                                    for (i in -1..1) drawCircle(RollPalette.Ink, 1.4.dp.toPx(), center + Offset(i * 5.dp.toPx(), 0f))
                                }
                            }
                            if (menu) AlbumMenu(above = false, dismiss = { menu = false }) {
                                MenuRow("保存位置", icon = { FolderGlyph(it) }) { menu = false; onLocation() }
                                MenuRow("连接日志", icon = { RollIcons.Terminal(it) }) { menu = false; onOpenDiagnostics() }
                            }
                        }
                    }
                }

                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = pad, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier.weight(0.92f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CameraBodyTrigger(
                            body = state.body,
                            enabled = !isConnecting,
                            onClick = { bodyPickerOpen = true },
                            compact = true
                        )
                        BoxWithConstraints(
                            Modifier.weight(1f, fill = false).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            val sceneW = minOf(maxWidth, 270.dp)
                            val sceneH = minOf(maxHeight, sceneW * 0.72f).coerceAtLeast(110.dp)
                            ConnectionScene(
                                link = state.link,
                                connecting = isConnecting,
                                title = cameraTitle,
                                onConnect = triggerConnect,
                                modifier = Modifier.width(sceneW).height(sceneH),
                                drag = follow,
                                body = state.body
                            )
                        }
                    }

                    Column(
                        Modifier
                            .weight(1.08f)
                            .fillMaxHeight()
                            .alpha(if (editingAddress) 0f else 1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val scroll = androidx.compose.runtime.key(state.link) { rememberScrollState() }
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(scroll),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AnimatedContent(
                                targetState = state.link,
                                modifier = Modifier.widthIn(max = 310.dp),
                                contentAlignment = Alignment.TopCenter,
                                transitionSpec = {
                                    val sign = if (targetState.ordinal > initialState.ordinal) 1 else -1
                                    (slideInHorizontally(tween(265)) { sign * it / 6 } + fadeIn(tween(180, 45)))
                                        .togetherWith(slideOutHorizontally(tween(185)) { -sign * it / 6 } + fadeOut(tween(130)))
                                }, label = "connection instructions"
                            ) { link ->
                                when (link) {
                                    Link.USB -> UsbGuideSection()
                                    Link.WIFI -> WifiGuideSection(
                                        mode = state.wifiMode, choose = actions::chooseWifi,
                                        manualIp = manualIp,
                                        onToggleIpField = { if (!isConnecting) showIpField = true },
                                        onOpenWifiSettings = actions::wifiSettings
                                    )
                                    Link.BLE -> BleGuideSection(
                                        nearby = state.nearby, canCheck = !isConnecting,
                                        onCheckBle = actions::checkBle, onSwitchLink = actions::choose
                                    )
                                }
                            }
                            AnimatedVisibility(state.message.isNotBlank(), enter = panelEnter, exit = panelExit) {
                                RollMessageBanner(
                                    state.message, isError,
                                    Modifier.padding(top = 6.dp).widthIn(max = 310.dp)
                                )
                            }
                        }

                        ConnectAction(label, !isConnecting, triggerConnect)
                        FloatingLinkDock(
                            selected = state.link, onSelect = actions::choose, drag = follow.value,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
            }
            if (editingAddress) {
                CameraAddressDialog(manualIp, onDismiss = { showIpField = false }) { address ->
                    manualIp = address
                    showIpField = false
                    if (!isConnecting) actions.connect(address)
                }
            }
            if (bodyPickerOpen) {
                CameraBodyPickerDialog(
                    selected = state.body,
                    onSelect = { chosen ->
                        actions.chooseBody(chosen)
                        bodyPickerOpen = false
                    },
                    onDismiss = { bodyPickerOpen = false }
                )
            }
            return@BoxWithConstraints
        }

        val heroWidth = minOf(maxWidth - 26.dp, if (compact) 262.dp else 354.dp)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().padding(start = pad, end = pad, top = if (compact) 8.dp else 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top
            ) {
                Column(Modifier.weight(1f)) {
                    RollPortWordmark(fontSize = logoSize)
                    StatusBadgeLine(phase = state.phase, link = state.link)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isError) RollCircleIconButton(onClick = triggerConnect, enabled = !isConnecting) {
                        RollIcons.Refresh(color = RollPalette.Ink, size = 18.dp)
                    }
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        RollCircleIconButton(onClick = { menu = true },
                            modifier = Modifier.semantics { contentDescription = "更多选项" }) {
                            Canvas(Modifier.size(20.dp)) {
                                for (i in -1..1) drawCircle(RollPalette.Ink, 1.5.dp.toPx(), center + Offset(i * 5.5.dp.toPx(), 0f))
                            }
                        }
                        if (menu) AlbumMenu(above = false, dismiss = { menu = false }) {
                            MenuRow("保存位置", icon = { FolderGlyph(it) }) { menu = false; onLocation() }
                            MenuRow("连接日志", icon = { RollIcons.Terminal(it) }) { menu = false; onOpenDiagnostics() }
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val room = maxHeight
                val scroll = androidx.compose.runtime.key(state.link) { rememberScrollState() }
                val extra = (if (state.message.isNotBlank()) 76.dp else 0.dp) +
                    (if (state.link == Link.BLE && state.nearby.isNotEmpty()) 136.dp else 0.dp)
                val reserved = if (compact) 170.dp else 188.dp
                val heroHeight by animateDpAsState(
                    minOf(heroWidth * 0.76f, (room - reserved - extra).coerceAtLeast(102.dp)),
                    tween(230), label = "camera space"
                )
                androidx.compose.runtime.LaunchedEffect(state.message, state.link) {
                    if (state.message.isNotBlank()) {
                        kotlinx.coroutines.delay(270)
                        if (scroll.maxValue in 1 until Int.MAX_VALUE) scroll.animateScrollTo(scroll.maxValue)
                    }
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(scroll).defaultMinSize(minHeight = room)
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CameraBodyTrigger(
                        body = state.body,
                        enabled = !isConnecting,
                        onClick = { bodyPickerOpen = true }
                    )
                    ConnectionScene(
                        link = state.link,
                        connecting = isConnecting,
                        title = cameraTitle,
                        onConnect = triggerConnect,
                        modifier = Modifier.width(heroWidth).height(heroHeight),
                        drag = follow,
                        body = state.body
                    )
                    Spacer(Modifier.height(if (compact) 5.dp else 13.dp))
                    AnimatedContent(
                        targetState = state.link,
                        modifier = Modifier.alpha(if (editingAddress) 0f else 1f).widthIn(max = 274.dp).heightIn(min = if (compact) 105.dp else 117.dp),
                        contentAlignment = Alignment.TopCenter,
                        transitionSpec = {
                            val sign = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (slideInHorizontally(tween(265)) { sign * it / 6 } + fadeIn(tween(180, 45)))
                                .togetherWith(slideOutHorizontally(tween(185)) { -sign * it / 6 } + fadeOut(tween(130)))
                        }, label = "connection instructions"
                    ) { link ->
                        when (link) {
                            Link.USB -> UsbGuideSection()
                            Link.WIFI -> WifiGuideSection(
                                mode = state.wifiMode, choose = actions::chooseWifi,
                                manualIp = manualIp,
                                onToggleIpField = { if (!isConnecting) showIpField = true },
                                onOpenWifiSettings = actions::wifiSettings
                            )
                            Link.BLE -> BleGuideSection(
                                nearby = state.nearby, canCheck = !isConnecting,
                                onCheckBle = actions::checkBle, onSwitchLink = actions::choose
                            )
                        }
                    }
                    AnimatedVisibility(state.message.isNotBlank(), enter = panelEnter, exit = panelExit) {
                        RollMessageBanner(state.message, isError,
                            Modifier.alpha(if (editingAddress) 0f else 1f).padding(top = 8.dp, start = pad, end = pad).widthIn(max = 320.dp))
                    }
                }
            }

            Column(Modifier.alpha(if (editingAddress) 0f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally) {
                ConnectAction(label, !isConnecting, triggerConnect)
                Spacer(Modifier.height(if (compact) 18.dp else 34.dp))
                FloatingLinkDock(
                    selected = state.link, onSelect = actions::choose, drag = follow.value,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = if (compact) 10.dp else 18.dp)
                )
            }
        }
        if (editingAddress) {
            CameraAddressDialog(manualIp, onDismiss = { showIpField = false }) { address ->
                manualIp = address
                showIpField = false
                if (!isConnecting) actions.connect(address)
            }
        }
        if (bodyPickerOpen) {
            CameraBodyPickerDialog(
                selected = state.body,
                onSelect = { chosen ->
                    actions.chooseBody(chosen)
                    bodyPickerOpen = false
                },
                onDismiss = { bodyPickerOpen = false }
            )
        }
    }
}

/** Same bounds, baseline and touch target in all modes, even when help or errors expand above. */
@Composable
private fun ConnectAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val ink = if (enabled) RollPalette.Ink else RollPalette.InkSecondary
    Box(
        Modifier.width(208.dp).height(54.dp).shadow(7.dp, CircleShape, spotColor = Color(0x36181716))
            .clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xff2c2b29), ink)))
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 16.sp, fontFamily = RollSans, fontWeight = FontWeight.SemiBold,
            color = RollPalette.OnDark, lineHeight = 22.sp, maxLines = 1)
    }
}

@Composable
private fun StatusBadgeLine(phase: Phase, link: Link) {
    val dotColor = when (phase) {
        Phase.CONNECTING -> RollPalette.Accent
        Phase.ERROR -> RollPalette.Error
        Phase.READY -> RollPalette.Ready
        Phase.IDLE -> RollPalette.Ink
    }
    val modeCode = when (link) {
        Link.USB -> "USB"
        Link.WIFI -> "Wi-Fi"
        Link.BLE -> "蓝牙"
    }
    val statusWord = when (phase) {
        Phase.IDLE -> "待机"
        Phase.CONNECTING -> "连接中"
        Phase.READY -> "已连接"
        Phase.ERROR -> "未连接"
    }
    val statusColor by animateColorAsState(dotColor, tween(180), label = "status light")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        AnimatedContent(
            targetState = "$modeCode · $statusWord",
            transitionSpec = { fadeIn(tween(160, 65)) togetherWith fadeOut(tween(95)) },
            label = "link status"
        ) { text ->
            Text(text, color = RollPalette.InkSecondary, fontSize = 12.sp,
                fontFamily = RollSans, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun UsbGuideSection() {
    Column(
        modifier = Modifier.width(241.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StepLine(number = "01", text = "打开相机，确认已插入存储卡")
        StepLine(number = "02", text = "用数据线连接相机和手机")
    }
}

@Composable
private fun WifiGuideSection(
    mode: WifiMode, choose: (WifiMode) -> Unit,
    manualIp: String,
    onToggleIpField: () -> Unit,
    onOpenWifiSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(max = 252.dp)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        WifiModes(mode, choose)
        StepLine(
            number = "01",
            text = if (mode == WifiMode.AP) "相机开启「连接至智能设备」" else "在「连接到计算机」中按 OK 开始配对"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "02",
                modifier = Modifier.width(22.dp),
                lineHeight = 20.sp, textAlign = TextAlign.Center,
                color = RollPalette.InkMuted,
                fontSize = 12.sp,
                fontFamily = RollSans
            )
            Surface(
                onClick = onOpenWifiSettings,
                shape = RoundedCornerShape(16.dp),
                color = RollPalette.Surface,
                border = BorderStroke(0.8.dp, RollPalette.BorderStrong)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RollIcons.Wifi(color = RollPalette.Ink, size = 14.dp)
                    Text(
                        text = if (mode == WifiMode.AP) "连接相机热点" else "Wi-Fi 设置",
                        color = RollPalette.Ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Text(
                text = manualIp.ifBlank { "输入相机 IP" },
                color = RollPalette.InkMuted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onToggleIpField)
                    .padding(vertical = 4.dp, horizontal = 4.dp)
            )
        }

    }
}

@Composable
private fun BleGuideSection(
    nearby: List<String>,
    canCheck: Boolean,
    onCheckBle: (String) -> Unit,
    onSwitchLink: (Link) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 320.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.width(241.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StepLine("01", "在相机上开启「配对」")
            StepLine("02", "检测机身，传图用 Wi-Fi 或 USB")
        }

        AnimatedVisibility(nearby.isNotEmpty(), enter = panelEnter, exit = panelExit) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(RollPalette.Surface)
                    .border(0.8.dp, RollPalette.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                nearby.forEach { deviceName ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(RollPalette.Paper)
                            .alpha(if (canCheck) 1f else 0.48f)
                            .clickable(
                                enabled = canCheck,
                                role = Role.Button,
                                onClick = { onCheckBle(deviceName) }
                            )
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(RollPalette.Ready)
                        )
                        Text(
                            text = deviceName,
                            color = RollPalette.Ink,
                            fontSize = 13.sp,
                            fontFamily = RollSans,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (canCheck) RollPalette.AccentSoft else RollPalette.SurfaceSubtle)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "检测连接",
                                color = if (canCheck) RollPalette.Accent else RollPalette.InkMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(RollPalette.Border)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickSwitchChip(
                        label = "Wi-Fi 传原图",
                        onClick = { onSwitchLink(Link.WIFI) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickSwitchChip(
                        label = "USB 传原图",
                        onClick = { onSwitchLink(Link.USB) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSwitchChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(RollPalette.SurfaceSubtle)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = RollPalette.Ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StepLine(
    number: String,
    text: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = number,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            color = RollPalette.InkMuted,
            fontSize = 12.sp,
            fontFamily = RollSans,
            modifier = Modifier.width(22.dp)
        )
        Text(
            text = text,
            color = RollPalette.InkSecondary,
            fontSize = 13.sp,
            fontFamily = RollSans,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun FloatingLinkDock(
    selected: Link,
    onSelect: (Link) -> Unit,
    drag: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .widthIn(max = 336.dp)
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(32.dp),
                ambientColor = Color(0x1E000000),
                spotColor = Color(0x22000000)
            ),
        shape = RoundedCornerShape(32.dp),
        color = RollPalette.Surface,
        border = BorderStroke(0.8.dp, RollPalette.Border)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(5.dp)) {
            val position = animateFloatAsState(
                targetValue = (selected.ordinal + drag).coerceIn(0f, 2f),
                animationSpec = spring(dampingRatio = 0.83f, stiffness = 460f),
                label = "connection switch"
            )
            val cell = (maxWidth - 8.dp) / 3f
            Box(
                Modifier
                    .offset { IntOffset(((cell + 4.dp).toPx() * position.value).roundToInt(), 0) }
                    .width(cell)
                    .height(46.dp)
                    .background(RollPalette.AccentSoft, CircleShape)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockSegment(
                    label = "USB",
                    selected = selected == Link.USB,
                    onClick = { onSelect(Link.USB) },
                    modifier = Modifier.weight(1f),
                    link = Link.USB
                )
                DockSegment(
                    label = "Wi-Fi",
                    selected = selected == Link.WIFI,
                    onClick = { onSelect(Link.WIFI) },
                    modifier = Modifier.weight(1f),
                    link = Link.WIFI
                )
                DockSegment(
                    label = "蓝牙",
                    selected = selected == Link.BLE,
                    onClick = { onSelect(Link.BLE) },
                    modifier = Modifier.weight(1f),
                    link = Link.BLE
                )
            }
        }
    }
}

@Composable
private fun DockSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    link: Link
) {
    val tint by animateColorAsState(
        if (selected) RollPalette.Accent else RollPalette.InkSecondary, tween(180), label = "link color"
    )
    val emphasis = animateFloatAsState(
        if (selected) 1.075f else 1f, spring(0.56f, 520f), label = "link icon"
    )

    Row(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(24.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.graphicsLayer { scaleX = emphasis.value; scaleY = emphasis.value }) {
            LinkGlyph(link, tint, selected, Modifier.size(19.dp))
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 13.sp,
            fontFamily = RollSans,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
