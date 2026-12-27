package studio.rollport.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.rollport.CaptureInfo
import studio.rollport.Shot
import java.time.format.DateTimeFormatter

@Composable
internal fun FrameButton(enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, shape = CircleShape, color = RollPalette.Surface,
        shadowElevation = 3.dp, border = BorderStroke(0.75.dp, RollPalette.Border)
    ) {
        val color = if (enabled) RollPalette.Ink else RollPalette.InkMuted
        Row(
            Modifier.height(40.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(Modifier.size(17.dp)) {
                val d = size.width
                val stroke = Stroke(d * 0.077f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawRoundRect(color, Offset(d * 0.07f, d * 0.10f), Size(d * 0.86f, d * 0.80f),
                    CornerRadius(d * 0.17f), style = stroke)
                drawCircle(color, d * 0.067f, Offset(d * 0.34f, d * 0.36f))
                drawPath(Path().apply {
                    moveTo(d * 0.19f, d * 0.69f)
                    lineTo(d * 0.37f, d * 0.51f)
                    lineTo(d * 0.48f, d * 0.61f)
                    lineTo(d * 0.66f, d * 0.43f)
                    lineTo(d * 0.82f, d * 0.61f)
                }, color, style = stroke)
            }
            Text("水印", color = color, maxLines = 1, fontSize = 13.sp,
                fontFamily = RollSans, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun CaptureSummary(info: CaptureInfo, spec: String, onOpen: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = "查看拍摄信息", onClick = onOpen)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(info.camera.ifEmpty { "拍摄信息" }, fontSize = 14.sp, maxLines = 1,
                modifier = Modifier.weight(1f, fill = false), overflow = TextOverflow.Ellipsis,
                color = RollPalette.Ink, fontWeight = FontWeight.Bold, fontFamily = RollSans)
            Box(Modifier.size(15.dp).border(1.dp, RollPalette.InkSecondary, CircleShape),
                contentAlignment = Alignment.Center) {
                Text("i", fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold,
                    color = RollPalette.InkSecondary, fontFamily = RollSans)
            }
        }
        if (info.settings.isNotEmpty()) {
            Text(info.settings.joinToString("  ·  "), fontSize = 13.sp, fontFamily = RollSans,
                color = RollPalette.Ink, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
        if (spec.isNotEmpty()) {
            Text(spec, color = RollPalette.InkSecondary, fontSize = 11.5.sp, fontFamily = RollSans,
                maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CaptureSheet(shot: Shot, info: CaptureInfo, dismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = RollPalette.Paper, contentColor = RollPalette.Ink, scrimColor = RollPalette.Scrim
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("拍摄信息", fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = RollSans)
            val entries = listOf(
                "相机" to info.camera, "镜头" to info.lens,
                "拍摄时间" to (info.taken ?: shot.captured)?.format(DateTimeFormatter.ofPattern("yyyy.MM.dd  HH:mm:ss")).orEmpty(),
                "焦距" to info.focal, "光圈" to info.aperture, "快门" to info.shutter, "感光度" to info.iso
            ).filter { it.second.isNotEmpty() }
            if (info.camera.isEmpty() && info.settings.isEmpty()) {
                Text("未读取到相机参数", color = RollPalette.InkSecondary, fontSize = 14.sp)
            }
            if (entries.isNotEmpty()) {
                Column(
                    Modifier.background(RollPalette.Surface, RoundedCornerShape(20.dp)).padding(17.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    entries.forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(label, color = RollPalette.InkSecondary, fontSize = 14.sp, fontFamily = RollSans)
                            Text(value, modifier = Modifier.weight(1f), textAlign = TextAlign.End,
                                fontWeight = FontWeight.SemiBold, fontSize = 14.sp, fontFamily = RollSans)
                        }
                    }
                }
            }
            listOfNotNull(shot.cover, shot.companionRaw).forEach { file ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(file.name, Modifier.weight(1f), color = RollPalette.Ink, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontFamily = RollSans)
                    Text(formatBytes(file.size), color = RollPalette.InkSecondary, fontSize = 13.sp, fontFamily = RollSans)
                }
            }
        }
    }
}
