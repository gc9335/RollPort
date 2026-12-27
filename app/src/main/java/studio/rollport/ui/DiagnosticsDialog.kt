package studio.rollport.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlinx.coroutines.delay
import studio.rollport.Link
import studio.rollport.Phase
import studio.rollport.RollState

@Composable
internal fun RollDiagnosticsDialog(
    state: RollState,
    readCacheSize: suspend () -> String,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf("") }
    LaunchedEffect(state.phase) {
        do {
            usage = readCacheSize()
            delay(1500)
        } while (state.phase == Phase.READY)
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    val dialogMaxH = (LocalConfiguration.current.screenHeightDp - 36).coerceIn(220, 560).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = dialogMaxH),
            shape = RoundedCornerShape(24.dp),
            color = RollPalette.Paper,
            border = BorderStroke(1.dp, RollPalette.Border),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RollIcons.Terminal(color = RollPalette.Ink, size = 18.dp)
                        Text(
                            text = "连接诊断",
                            color = RollPalette.Ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(RollPalette.Surface)
                                .clickable(role = Role.Button) {
                                    val summary = buildDiagnosticsText(state)
                                    clipboard.setText(AnnotatedString(summary))
                                    copied = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (copied) {
                                    RollIcons.Check(color = RollPalette.Ready, size = 14.dp)
                                } else {
                                    RollIcons.Copy(color = RollPalette.InkSecondary, size = 14.dp)
                                }
                                Text(
                                    text = if (copied) "已复制" else "复制",
                                    color = if (copied) RollPalette.Ready else RollPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(RollPalette.Surface)
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            RollIcons.Close(color = RollPalette.Ink, size = 16.dp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 当前会话摘要行
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(RollPalette.Surface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${linkLabel(state.link)} · ${phaseLabel(state.phase)}",
                        color = RollPalette.Ink,
                        fontSize = 12.sp,
                        fontFamily = RollSans,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (usage.isEmpty()) "" else "缓存 $usage",
                        color = RollPalette.InkSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        fontFamily = RollSans
                    )
                }

                if (state.message.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    RollMessageBanner(
                        message = state.message,
                        isError = state.phase == Phase.ERROR,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 72.dp, max = 340.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(RollPalette.Surface)
                        .padding(12.dp)
                ) {
                    if (state.diagnostics.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂无诊断日志",
                                color = RollPalette.InkMuted,
                                fontSize = 13.sp,
                                fontFamily = RollSans
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(state.diagnostics) { index, line ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%02d", index + 1),
                                        color = RollPalette.InkMuted,
                                        fontSize = 11.sp,
                                        fontFamily = RollSans,
                                        modifier = Modifier.width(20.dp)
                                    )
                                    Text(
                                        text = line,
                                        color = RollPalette.Ink,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        fontFamily = RollSans,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun linkLabel(link: Link): String = when (link) {
    Link.USB -> "USB"
    Link.WIFI -> "Wi-Fi"
    Link.BLE -> "蓝牙"
}

private fun phaseLabel(phase: Phase): String = when (phase) {
    Phase.IDLE -> "待机"
    Phase.CONNECTING -> "连接中"
    Phase.READY -> "已连接"
    Phase.ERROR -> "异常"
}

private fun buildDiagnosticsText(state: RollState): String = buildString {
    appendLine("RollPort Diagnostics")
    appendLine("Camera: ${state.camera}")
    appendLine("Link: ${state.link} | Phase: ${state.phase} | Session: ${state.session}")
    if (state.message.isNotBlank()) {
        appendLine("Message: ${state.message}")
    }
    if (state.diagnostics.isNotEmpty()) {
        appendLine("---")
        state.diagnostics.forEachIndexed { idx, item ->
            appendLine("${idx + 1}. $item")
        }
    }
}
