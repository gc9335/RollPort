package studio.rollport.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.rollport.parseAddress
import java.net.InetAddress

/** Keep the camera at its original size while only this sheet moves with the IME. */
@Composable
internal fun CameraAddressDialog(initial: String, onDismiss: () -> Unit, connect: (String) -> Unit) {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val window = activity?.window
        val original = window?.attributes?.softInputMode
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        onDispose { if (original != null) window.setSoftInputMode(original) }
    }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var ip by rememberSaveable { mutableStateOf(initial) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = remember { FocusRequester() }
        fun submit() {
            val parsed = runCatching { InetAddress.getByAddress(parseAddress(ip)).hostAddress }
            val address = parsed.getOrNull()
            if (address == null) {
                error = parsed.exceptionOrNull()?.message ?: "请检查相机 IP"
            } else {
                keyboard?.hide()
                connect(address)
            }
        }
        Box(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(14.dp),
            contentAlignment = Alignment.BottomCenter) {
            Surface(shape = RoundedCornerShape(25.dp), color = RollPalette.Paper,
                border = BorderStroke(0.8.dp, RollPalette.Border), shadowElevation = 5.dp,
                modifier = Modifier.widthIn(max = 410.dp).fillMaxWidth()) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 15.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("相机 IP", Modifier.weight(1f), color = RollPalette.Ink,
                            fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        RollCircleIconButton(onDismiss, Modifier.semantics { contentDescription = "关闭地址输入" },
                            size = 33.dp) { RollIcons.Close(RollPalette.Ink, size = 15.dp) }
                    }
                    OutlinedTextField(value = ip, onValueChange = { value ->
                        val digits = value.replace('。', '.').replace('．', '.').filter { it in '0'..'9' || it == '.' }
                        if (digits.length <= 15) { ip = digits; error = null }
                    }, modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        .semantics { contentDescription = "输入相机 IPv4 地址" },
                        placeholder = { Text("机身显示的 IPv4 地址", color = RollPalette.InkMuted) },
                        shape = RoundedCornerShape(15.dp), singleLine = true, isError = error != null,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RollPalette.Accent,
                            focusedTextColor = RollPalette.Ink, cursorColor = RollPalette.Accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }))
                    error?.let { Text(it, color = RollPalette.Error, fontSize = 12.sp) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { keyboard?.hide(); connect("") }) {
                            Text("自动查找", color = RollPalette.InkSecondary)
                        }
                        Button(onClick = { submit() }, enabled = ip.isNotBlank(), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = RollPalette.Ink,
                                contentColor = RollPalette.OnDark)) { Text("连接相机") }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
