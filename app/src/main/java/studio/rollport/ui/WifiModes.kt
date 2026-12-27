package studio.rollport.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import studio.rollport.PairRequest
import studio.rollport.WifiMode

@Composable
internal fun WifiModes(mode: WifiMode, choose: (WifiMode) -> Unit) {
    var help by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        SlidingTabs(listOf("热点 AP", "局域网 STA"), mode.ordinal,
            { choose(WifiMode.entries[it]) }, Modifier.weight(1f), compact = true)
        Box(Modifier.size(39.dp).clip(CircleShape).clickable(role = Role.Button) { help = true }
            .semantics { contentDescription = "Wi-Fi 连接指引" }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.dp).background(RollPalette.SurfaceSubtle, CircleShape),
                contentAlignment = Alignment.Center) {
                Text("?", color = RollPalette.InkSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    if (help) {
        val sta = mode == WifiMode.STA
        val steps = if (sta) listOf(
            "手机开启个人热点，或让两台设备使用同一个路由器。",
            "相机进入「设定菜单 › 连接到计算机 › 网络设定 › 创建配置文件 › 搜索 Wi-Fi 网络」。",
            "选择手机热点或同一个 Wi-Fi，输入密码，IP 选「自动获得」。在机身按 OK 开始配对。",
            "在归片点「连接相机」。如有提示，输入机身显示的验证码，配对后在相机按 OK。",
            "若找不到相机，可在「手动 IPv4」填入相机获得的地址。"
        ) else listOf(
            "相机打开「设定菜单 › 连接至智能设备 › Wi-Fi 连接 › 建立 Wi-Fi 连接」。",
            "手机在 Wi-Fi 设置里选机身显示的网络，输入相机密码。提示无法上网时仍保持连接。",
            "退出占用相机的其他传图应用，回到归片点「连接相机」。"
        )
        Dialog(onDismissRequest = { help = false }) {
            Surface(color = RollPalette.Paper, shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(if (sta) "局域网连接 · STA" else "相机热点 · AP", fontWeight = FontWeight.Bold,
                        color = RollPalette.Ink, fontSize = 19.sp)
                    steps.forEachIndexed { index, body ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text((index + 1).toString(), color = RollPalette.Accent, fontSize = 14.sp,
                                lineHeight = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(13.dp))
                            Text(body, color = RollPalette.InkSecondary, fontSize = 14.sp, lineHeight = 22.sp)
                        }
                    }
                    TextButton(onClick = { help = false }, Modifier.align(Alignment.End)) {
                        Text("知道了", color = RollPalette.Accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PairCamera(request: PairRequest, reply: (String?) -> Unit) {
    var input by remember(request) { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    fun submit() {
        if (input.length == request.digits) {
            keyboard?.hide()
            reply(input)
        }
    }
    AlertDialog(
        onDismissRequest = { reply(null) },
        containerColor = RollPalette.Paper,
        title = { Text("配对 ${request.model}", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = input, onValueChange = { input = it.filter { c -> c in '0'..'9' }.take(request.digits) },
                label = { Text("相机显示的 ${request.digits} 位验证码") },
                singleLine = true, shape = RoundedCornerShape(15.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() })
            )
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = input.length == request.digits) { Text("确认配对") }
        },
        dismissButton = { TextButton(onClick = { reply(null) }) { Text("取消") } }
    )
}
