package studio.rollport.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import studio.rollport.*

internal sealed interface FrameInput {
    data class Camera(val shots: List<Shot>, val format: DownloadFormat, val preview: Preview?) : FrameInput
    data class Local(val uri: Uri) : FrameInput
}

private fun SharedPreferences.frameSpec() = FrameSpec(
    ratio = FrameRatio.entries.firstOrNull { it.name == getString("ratio", "") } ?: FrameRatio.ORIGINAL,
    inset = getInt("inset", 9).coerceIn(4, 16), blur = getInt("blur", 55).coerceIn(0, 100),
    showSignature = getBoolean("signed", false),
    signature = getString("signature", "").orEmpty(),
    font = SignatureFont.entries.firstOrNull { it.name == getString("script", "") } ?: SignatureFont.WEN_KAI
)

private fun SharedPreferences.saveSpec(spec: FrameSpec) {
    edit().putString("ratio", spec.ratio.name).putInt("inset", spec.inset).putInt("blur", spec.blur)
        .putBoolean("signed", spec.showSignature)
        .putString("signature", spec.signature).putString("script", spec.font.name).apply()
}

@Composable
internal fun FrameEditor(input: FrameInput, actions: RollActions, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val prefs = remember { app.getSharedPreferences("frame", Context.MODE_PRIVATE) }
    val camera = input as? FrameInput.Camera
    val shots = camera?.shots.orEmpty()
    val count = shots.size.coerceAtLeast(1)
    var index by remember(input) { mutableIntStateOf(0) }
    val shot = shots.getOrNull(index)
    val withRaw = camera?.format == DownloadFormat.BOTH && shots.any { it.negative != null }
    var preview by remember(input, index) { mutableStateOf(if (index == 0) camera?.preview else null) }
    var spec by remember(input) { mutableStateOf(prefs.frameSpec()) }
    val info = preview?.info ?: CaptureInfo()
    val photo = preview?.bitmap
    val mark = spec.imprint(info, shot)
    val renderer = remember { FrameRenderer(app) }
    val rendering = remember { Mutex() }
    val scope = rememberCoroutineScope()
    var image by remember(input, index) { mutableStateOf<Bitmap?>(null) }
    var visible by remember(input, index) { mutableStateOf<FrameSpec?>(null) }
    var exported by remember(input) { mutableStateOf<FrameSpec?>(null) }
    var busy by remember { mutableStateOf<Job?>(null) }
    var sharing by remember(input) { mutableStateOf(false) }
    var shared by remember(input) { mutableIntStateOf(0) }
    var completed by remember(input, spec) { mutableIntStateOf(0) }
    var error by remember(input) { mutableStateOf("") }
    var notice by remember(input) { mutableStateOf("") }
    var inspect by remember(input) { mutableStateOf(false) }
    LaunchedEffect(notice) {
        if (notice.isNotEmpty()) {
            delay(1800)
            notice = ""
        }
    }
    LaunchedEffect(input, index) {
        error = ""
        try {
            if (input is FrameInput.Local) preview = pickedPreview(app, input.uri)
            else if (shot != null && preview?.bitmap == null) preview = actions.preview(shot)
            if (preview?.bitmap == null) error = "无法预览这张照片，请检查相机连接"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "无法读取这张照片，请选择可预览的图片"
        }
    }
    LaunchedEffect(photo, spec) {
        if (photo == null) return@LaunchedEffect
        val request = spec
        val stamp = mark
        error = ""
        try {
            image = withContext(Dispatchers.Default) {
                rendering.withLock {
                    ensureActive()
                    renderer.render(FramePixels(photo), request, stamp, 1_800_000)
                }
            }
            visible = request
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "无法生成预览，请调整画幅后重试"
        }
    }
    DisposableEffect(busy != null) {
        val previous = view.keepScreenOn
        if (busy != null) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    fun back() {
        when {
            inspect -> inspect = false
            busy != null -> busy?.cancel()
            else -> onBack()
        }
    }
    BackHandler { back() }

    fun save() {
        if (busy != null || visible != spec || photo == null) return
        focus.clearFocus()
        val request = spec
        error = ""
        busy = scope.launch {
            try {
                when (input) {
                    is FrameInput.Camera -> {
                        // Keep only one full-size source and output in memory, even for large selections.
                        for (i in completed until count) {
                            ensureActive()
                            val metadata = if (i == index) info else CaptureInfo()
                            actions.export(shots[i], request, metadata, withRaw)
                            completed = i + 1
                        }
                    }
                    is FrameInput.Local -> exportPicked(app, input.uri, request, info)
                }
                prefs.saveSpec(request)
                exported = request
                notice = if (withRaw) "已保存水印图和 NEF" else "已保存 $count 张水印图"
            } catch (e: CancellationException) {
                notice = "已取消，完成 $completed / $count"
                throw e
            } catch (_: OutOfMemoryError) {
                error = "可用内存不足，请关闭其他应用后重试"
            } catch (e: Exception) {
                error = "已完成 $completed / $count，" + (e.message?.take(70) ?: "请检查连接或存储空间")
            } finally {
                busy = null
            }
        }
    }

    val saved = exported == spec
    val hasEffect = spec.style != FrameStyle.NONE || !mark.blank
    val reduceMotion = LocalReduceMotion.current
    fun share() {
        if (busy != null || visible != spec || photo == null || !hasEffect) return
        focus.clearFocus()
        val request = spec
        val metadata = if (count > 1) CaptureInfo() else info
        val picked = (input as? FrameInput.Local)?.uri
        error = ""
        shared = 0
        sharing = true
        val job = scope.launch {
            try {
                actions.shareFrames(shots, request, metadata, picked) { done ->
                    shared = done.coerceIn(0, count)
                }
                prefs.saveSpec(request)
            } catch (e: CancellationException) {
                notice = "已取消分享"
                throw e
            } catch (_: OutOfMemoryError) {
                error = "可用内存不足，请关闭其他应用后重试"
            } catch (e: Exception) {
                error = "无法分享水印图，" + (e.message?.takeIf { it.isNotBlank() }?.take(70) ?: "请检查连接或存储空间")
            } finally {
                sharing = false
                shared = 0
                busy = null
            }
        }
        if (job.isActive) busy = job
    }
    Surface(modifier = Modifier.fillMaxSize(), color = RollPalette.Paper) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight && maxHeight < 500.dp
            val compact = maxHeight < 490.dp
            val panelHeight = if (maxHeight < 380.dp) 148.dp else 255.dp
            Column(
                Modifier.fillMaxSize()
                    .padding(horizontal = if (isLandscape) 12.dp else 16.dp)
                    .padding(
                        top = if (compact) 3.dp else 11.dp,
                        bottom = if (compact) 4.dp else 15.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val narrow = this@BoxWithConstraints.maxWidth < 360.dp
                val saving = busy != null && !sharing
                val ready = visible == spec && !saved && hasEffect
                val canShare = busy == null && visible == spec && photo != null && hasEffect
                Row(
                    Modifier.fillMaxWidth().heightIn(min = if (isLandscape) 40.dp else 46.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RollCircleIconButton(onClick = ::back, size = if (isLandscape) 34.dp else 38.dp,
                        modifier = Modifier.semantics { contentDescription = "返回照片" }) {
                        RollIcons.ChevronLeft(RollPalette.Ink)
                    }
                    Text(if (count > 1) "批量水印" else "水印预览",
                        Modifier.weight(1f).padding(start = if (narrow) 8.dp else 12.dp, end = 8.dp),
                        fontWeight = FontWeight.Bold, fontSize = if (isLandscape) 16.sp else 18.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = RollPalette.Ink, fontFamily = RollSans)
                    if (sharing) {
                        Surface(
                            onClick = { busy?.cancel() },
                            shape = CircleShape, color = RollPalette.AccentSoft,
                            border = BorderStroke(1.dp, RollPalette.Accent.copy(alpha = 0.35f))
                        ) {
                            Row(Modifier.heightIn(min = if (isLandscape) 36.dp else 40.dp)
                                .padding(horizontal = if (isLandscape || narrow) 12.dp else 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!reduceMotion) CircularProgressIndicator(Modifier.size(13.dp),
                                    strokeWidth = 1.4.dp, color = RollPalette.Accent)
                                Text(if (count > 1) "取消分享 $shared/$count" else "取消分享",
                                    fontWeight = FontWeight.SemiBold, fontFamily = RollSans, fontSize = 13.sp,
                                    maxLines = 1, color = RollPalette.Accent)
                            }
                        }
                    } else {
                        if (!saving) {
                            ShareButton(
                                enabled = canShare,
                                onClick = ::share,
                                compact = isLandscape || narrow
                            )
                            Spacer(Modifier.width(if (isLandscape || narrow) 6.dp else 8.dp))
                        }
                        Surface(
                            onClick = { if (saving) busy?.cancel() else save() },
                            enabled = saving || ready,
                            shape = CircleShape, color = if (saved) RollPalette.AccentSoft else if (ready || saving)
                                RollPalette.Ink else RollPalette.SurfacePressed
                        ) {
                            Row(Modifier.heightIn(min = if (isLandscape) 36.dp else 40.dp)
                                .padding(horizontal = if (isLandscape || narrow) 12.dp else 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (saving && !reduceMotion) CircularProgressIndicator(Modifier.size(13.dp),
                                    strokeWidth = 1.4.dp, color = RollPalette.OnDark)
                                if (saved) RollIcons.Check(RollPalette.Accent, size = 14.dp)
                                Text(when {
                                    saving -> if (count > 1) "取消保存 ${(completed + 1).coerceAtMost(count)}/$count" else "取消保存"
                                    saved -> "已保存"
                                    completed > 0 -> "继续保存"
                                    count > 1 -> "保存 $count 张"
                                    else -> "保存水印图"
                                }, fontWeight = FontWeight.SemiBold, fontFamily = RollSans, fontSize = 13.sp,
                                    maxLines = 1, color = when {
                                        saved -> RollPalette.Accent
                                        ready || saving -> RollPalette.OnDark
                                        else -> RollPalette.InkMuted
                                    })
                            }
                        }
                    }
                }
                if (isLandscape) {
                    Row(
                        Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier.weight(1f).fillMaxWidth().padding(vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val bitmap = image
                                if (bitmap != null) {
                                    Image(bitmap.asImageBitmap(), "水印预览", contentScale = ContentScale.Fit,
                                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                                        modifier = Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height)
                                            .shadow(9.dp)
                                            .clickable(onClickLabel = "放大查看水印") {
                                                focus.clearFocus()
                                                inspect = true
                                            })
                                } else if (error.isEmpty()) {
                                    CircularProgressIndicator(Modifier.size(24.dp), color = RollPalette.Ink, strokeWidth = 2.dp)
                                }
                                SaveNotice(notice, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
                            }
                            if (error.isNotEmpty()) {
                                RollMessageBanner(error, true, Modifier.padding(top = 4.dp))
                            }
                            if (count > 1) {
                                Row(Modifier.height(34.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    RollCircleIconButton(onClick = { index-- }, enabled = busy == null && index > 0,
                                        size = 28.dp, modifier = Modifier.semantics { contentDescription = "上一张预览" }) {
                                        RollIcons.ChevronLeft(if (index > 0) RollPalette.Ink else RollPalette.BorderStrong, size = 14.dp)
                                    }
                                    Text("${index + 1} / $count", fontSize = 12.sp, color = RollPalette.InkSecondary)
                                    RollCircleIconButton(onClick = { index++ }, enabled = busy == null && index < count - 1,
                                        size = 28.dp, modifier = Modifier.semantics { contentDescription = "下一张预览" }) {
                                        RollIcons.ChevronRight(if (index < count - 1) RollPalette.Ink else RollPalette.BorderStrong, size = 14.dp)
                                    }
                                }
                            }
                        }
                        if (photo != null || count > 1) {
                            FrameControls(
                                spec, info, shot, count > 1,
                                modifier = Modifier.width(304.dp).fillMaxHeight(),
                                change = { if (busy == null) spec = it }
                            )
                        }
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = if (compact) 3.dp else 12.dp),
                        contentAlignment = Alignment.Center) {
                        val bitmap = image
                        if (bitmap != null) {
                            Image(bitmap.asImageBitmap(), "水印预览", contentScale = ContentScale.Fit,
                                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                                modifier = Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height)
                                    .shadow(9.dp)
                                    .clickable(onClickLabel = "放大查看水印") {
                                        focus.clearFocus()
                                        inspect = true
                                    })
                        } else if (error.isEmpty()) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = RollPalette.Ink, strokeWidth = 2.dp)
                        }
                        SaveNotice(notice, Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp))
                    }
                    if (error.isNotEmpty()) {
                        RollMessageBanner(error, true, Modifier.padding(bottom = 8.dp))
                    }
                    if (count > 1) {
                        Row(Modifier.height(42.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                            RollCircleIconButton(onClick = { index-- }, enabled = busy == null && index > 0,
                                size = 32.dp, modifier = Modifier.semantics { contentDescription = "上一张预览" }) {
                                RollIcons.ChevronLeft(if (index > 0) RollPalette.Ink else RollPalette.BorderStrong, size = 16.dp)
                            }
                            Text("${index + 1} / $count", fontSize = 13.sp, color = RollPalette.InkSecondary)
                            RollCircleIconButton(onClick = { index++ }, enabled = busy == null && index < count - 1,
                                size = 32.dp, modifier = Modifier.semantics { contentDescription = "下一张预览" }) {
                                RollIcons.ChevronRight(if (index < count - 1) RollPalette.Ink else RollPalette.BorderStrong, size = 16.dp)
                            }
                        }
                    }
                    if (withRaw) {
                        Text("同时保存未修改的 NEF 原片", Modifier.padding(bottom = 6.dp), fontSize = 12.sp,
                            color = RollPalette.InkSecondary)
                    }
                    if (shot?.cover?.raw == true) {
                        Text("使用 NEF 内嵌图导出 JPG", Modifier.padding(bottom = 7.dp), color = RollPalette.InkSecondary,
                            fontFamily = RollSans, fontSize = 12.sp)
                    }
                    if (photo != null || count > 1) {
                        FrameControls(
                            spec, info, shot, count > 1,
                            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                                .heightIn(max = panelHeight),
                            change = { if (busy == null) spec = it }
                        )
                    }
                }
            }
            val output = image
            androidx.compose.animation.AnimatedVisibility(
                visible = inspect && output != null,
                enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(160)) + scaleIn(initialScale = 0.96f),
                exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(140))
            ) {
                if (output != null) InspectFrame(output) { inspect = false }
            }
        }
    }
}

@Composable
private fun InspectFrame(bitmap: Bitmap, dismiss: () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color(0xff121210)), contentAlignment = Alignment.Center) {
        Image(bitmap.asImageBitmap(), "查看水印细节", contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .pointerInput(bitmap) {
                    detectTapGestures(
                        onTap = { dismiss() },
                        onDoubleTap = { point ->
                            zoom = if (zoom > 1.01f) 1f else 3f
                            pan = (Offset(size.width / 2f, size.height / 2f) - point) * (zoom - 1f)
                        }
                    )
                }
                .pointerInput(bitmap) {
                    detectTransformGestures { center, move, scale, _ ->
                        val next = (zoom * scale).coerceIn(1f, 5f)
                        val middle = Offset(size.width / 2f, size.height / 2f)
                        val target = pan + move + (middle + pan - center) * (next / zoom - 1f)
                        val bounds = middle * (next - 1f)
                        pan = Offset(target.x.coerceIn(-bounds.x, bounds.x), target.y.coerceIn(-bounds.y, bounds.y))
                        zoom = next
                    }
                }
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                })
        RollCircleIconButton(onClick = dismiss, size = 39.dp, modifier = Modifier.align(Alignment.TopEnd)
            .padding(16.dp).semantics { contentDescription = "关闭预览" }) {
            RollIcons.Close(RollPalette.Ink)
        }
    }
}
