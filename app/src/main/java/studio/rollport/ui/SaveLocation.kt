package studio.rollport.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.rollport.DownloadFolder

@Composable
internal fun FolderGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val s = size.minDimension
        val path = Path().apply {
            moveTo(.075f*s, .31f*s)
            quadraticBezierTo(.075f*s, .18f*s, .185f*s, .18f*s)
            lineTo(.39f*s, .18f*s)
            lineTo(.5f*s, .30f*s)
            lineTo(.81f*s, .30f*s)
            quadraticBezierTo(.925f*s, .30f*s, .925f*s, .42f*s)
            lineTo(.925f*s, .73f*s)
            quadraticBezierTo(.925f*s, .84f*s, .81f*s, .84f*s)
            lineTo(.19f*s, .84f*s)
            quadraticBezierTo(.075f*s, .84f*s, .075f*s, .73f*s)
            close()
        }
        drawPath(path, color, style = Stroke(s * .076f, join = StrokeJoin.Round))
    }
}

@Composable
internal fun SaveLocation(onChanged: () -> Unit, close: () -> Unit) {
    val app = LocalContext.current.applicationContext
    var folder by remember { mutableStateOf(DownloadFolder.read(app)) }
    var problem by remember { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun choose(tree: Uri?) {
        choosing = true
        problem = ""
        scope.launch {
            try {
                val next = withContext(Dispatchers.IO) { DownloadFolder.choose(app, tree) }
                if (folder.tree != next.tree) onChanged()
                folder = next
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problem = "无法使用该文件夹，请选择其他本地目录"
            } finally {
                choosing = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) result.data?.data?.let { choose(it) }
    }
    Dialog(
        onDismissRequest = { if (!choosing) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = RollPalette.Paper,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 400.dp)
                .padding(vertical = 10.dp)
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(19.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("保存位置", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 19.sp,
                        color = RollPalette.Ink)
                    Text("完成", Modifier.clip(CircleShape).clickable(enabled = !choosing, role = Role.Button,
                        onClick = close).padding(9.dp), fontSize = 14.sp, color = RollPalette.Accent,
                        fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.fillMaxWidth().background(RollPalette.Surface, RoundedCornerShape(18.dp))
                    .padding(15.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FolderGlyph(RollPalette.Accent, Modifier.size(23.dp))
                    Text(folder.label, Modifier.weight(1f), color = RollPalette.Ink, fontSize = 14.sp,
                        maxLines = 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                }
                if (problem.isNotBlank()) Text(problem, fontSize = 13.sp, color = RollPalette.Error)
                Surface(onClick = {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                    folder.tree?.let { intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
                    runCatching { picker.launch(intent) }.onFailure { problem = "手机未提供文件夹选择器" }
                }, enabled = !choosing, shape = CircleShape, color = RollPalette.AccentSoft) {
                    Box(Modifier.fillMaxWidth().height(47.dp), contentAlignment = Alignment.Center) {
                        Text("选择文件夹", fontSize = 15.sp, color = RollPalette.Accent, fontWeight = FontWeight.Bold)
                    }
                }
                if (folder.tree != null) Text("恢复默认位置", fontSize = 13.sp, color = RollPalette.InkSecondary,
                    modifier = Modifier.align(Alignment.CenterHorizontally).clip(CircleShape)
                        .clickable(enabled = !choosing, role = Role.Button) { choose(null) }
                        .padding(horizontal = 13.dp, vertical = 7.dp))
            }
        }
    }
}
