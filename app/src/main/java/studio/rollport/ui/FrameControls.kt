package studio.rollport.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import studio.rollport.*
import kotlin.math.roundToInt

@Composable
internal fun FrameControls(
    spec: FrameSpec, info: CaptureInfo, shot: Shot?, batch: Boolean, modifier: Modifier,
    change: (FrameSpec) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val focus = LocalFocusManager.current
    Column(modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        SlidingTabs(listOf("柔焦相框", "参数", "签名"), tab, onSelect = {
            focus.clearFocus()
            tab = it
        }, modifier = Modifier.width(258.dp), compact = true)
        Spacer(Modifier.height(11.dp))
        Surface(
            shape = RoundedCornerShape(24.dp), color = RollPalette.Surface,
            border = BorderStroke(0.8.dp, RollPalette.Border), modifier = Modifier.fillMaxWidth()
        ) {
            AnimatedContent(
                tab, transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (fadeIn(tween(145, 75)) + slideInHorizontally(tween(215)) { it / 7 * direction })
                        .togetherWith(fadeOut(tween(115)) + slideOutHorizontally(tween(140)) { -it / 7 * direction })
                }, label = "edit tools"
            ) { page ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    when (page) {
                        0 -> StylePanel(spec, change)
                        1 -> ImprintPanel(spec, info, shot, batch, change)
                        else -> SignaturePanel(spec, change)
                    }
                }
            }
        }
    }
}

@Composable
private fun StylePanel(spec: FrameSpec, change: (FrameSpec) -> Unit) {
    val ratios = FrameRatio.entries
    val scroll = rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        scroll.scrollTo(with(density) { ((spec.ratio.ordinal * 62 - 92).dp).roundToPx() }.coerceAtLeast(0))
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (ratio in ratios) {
            val active = ratio == spec.ratio
            val touch = remember { MutableInteractionSource() }
            val color by animateColorAsState(
                if (active) RollPalette.Accent else RollPalette.InkSecondary,
                tween(150), label = "ratio color"
            )
            val fill by animateColorAsState(
                if (active) RollPalette.AccentSoft else RollPalette.Paper,
                tween(150), label = "ratio fill"
            )
            val framePop = animateFloatAsState(
                if (active) 1.09f else 1f,
                spring(dampingRatio = 0.60f, stiffness = 520f), label = "ratio frame"
            )
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .pressFeedback(touch)
                    .width(56.dp)
                    .height(68.dp)
                    .clip(shape)
                    .background(fill)
                    .then(
                        if (active) Modifier.border(0.8.dp, RollPalette.Accent.copy(alpha = 0.30f), shape)
                        else Modifier
                    )
                    .selectable(active, interactionSource = touch, indication = null, role = Role.RadioButton) {
                        change(spec.copy(ratio = ratio))
                        scope.launch {
                            val x = with(density) { ((ratio.ordinal * 62 - 92).dp).roundToPx() }
                            scroll.animateScrollTo(x.coerceAtLeast(0))
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier
                        .size(29.dp)
                        .graphicsLayer {
                            scaleX = framePop.value
                            scaleY = framePop.value
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val r = if (ratio == FrameRatio.ORIGINAL) 1.4f else ratio.aspect
                    Box(
                        Modifier
                            .size(24.dp * r.coerceAtMost(1f), 24.dp / r.coerceAtLeast(1f))
                            .background(
                                if (active) RollPalette.Accent.copy(alpha = 0.12f) else Color.Transparent,
                                RoundedCornerShape(3.dp)
                            )
                            .border(1.5.dp, color, RoundedCornerShape(3.dp))
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(ratio.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        PropertySlider("边距", spec.inset, 4f..16f, Modifier.weight(1f)) { change(spec.copy(inset = it)) }
        PropertySlider("模糊", spec.blur, 0f..100f, Modifier.weight(1f)) { change(spec.copy(blur = it)) }
    }
}

@Composable
private fun PropertySlider(
    label: String, number: Int, range: ClosedFloatingPointRange<Float>,
    modifier: Modifier, onValue: (Int) -> Unit
) {
    val dragSource = remember { MutableInteractionSource() }
    val dragging by dragSource.collectIsDraggedAsState()
    val labelTint by animateColorAsState(
        if (dragging) RollPalette.Accent else RollPalette.InkSecondary,
        tween(140), label = "slider label"
    )
    val labelScale = animateFloatAsState(
        if (dragging) 1.05f else 1f,
        spring(dampingRatio = 0.7f, stiffness = 520f), label = "slider label scale"
    )
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            color = labelTint,
            fontFamily = RollSans,
            fontSize = 12.sp,
            fontWeight = if (dragging) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.graphicsLayer {
                scaleX = labelScale.value
                scaleY = labelScale.value
            }
        )
        Slider(
            value = number.toFloat(),
            onValueChange = { onValue(it.roundToInt()) },
            valueRange = range,
            interactionSource = dragSource,
            colors = SliderDefaults.colors(
                thumbColor = RollPalette.Accent,
                activeTrackColor = RollPalette.Accent,
                inactiveTrackColor = RollPalette.SurfacePressed
            ),
            modifier = Modifier.weight(1f).semantics { contentDescription = label }
        )
    }
}

@Composable
private fun ImprintPanel(
    spec: FrameSpec, info: CaptureInfo, shot: Shot?, batch: Boolean, change: (FrameSpec) -> Unit
) {
    val fields = StampField.entries
    val all = fields.toSet()
    val available = if (batch) all else fields.filter {
        !FrameSpec(fields = setOf(it)).imprint(info, shot).blank
    }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (line in 0..1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { index ->
                    val field = fields.getOrNull(line * 4 + index)
                    val enabled = if (field == null) available.isNotEmpty() else field in available
                    val checked = enabled && if (field == null) spec.fields.containsAll(available) else field in spec.fields
                    val touch = remember { MutableInteractionSource() }
                    val bg by animateColorAsState(
                        if (checked) RollPalette.AccentSoft else RollPalette.Paper,
                        tween(145), label = "field choice"
                    )
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .pressFeedback(touch)
                            .height(62.dp)
                            .clip(shape)
                            .background(bg)
                            .then(
                                if (checked) Modifier.border(0.8.dp, RollPalette.Accent.copy(alpha = 0.28f), shape)
                                else Modifier
                            )
                            .selectable(
                                selected = checked,
                                enabled = enabled,
                                interactionSource = touch,
                                indication = null,
                                role = Role.Checkbox
                            ) {
                                val next = when {
                                    field == null -> if (checked) emptySet() else all
                                    checked -> spec.fields - field
                                    else -> spec.fields + field
                                }
                                change(spec.copy(fields = next))
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                    ) {
                        MarkCheck(checked)
                        Text(
                            text = field?.title ?: "全选",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (checked) RollPalette.Accent else if (enabled) RollPalette.InkSecondary
                            else RollPalette.InkMuted.copy(alpha = .48f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkCheck(active: Boolean) {
    val color by animateColorAsState(
        if (active) RollPalette.Accent else RollPalette.BorderStrong,
        tween(150), label = "imprint tint"
    )
    val pop = animateFloatAsState(
        if (active) 1f else 0.94f,
        spring(dampingRatio = 0.62f, stiffness = 540f), label = "imprint pop"
    )
    Box(
        Modifier
            .size(21.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .border(1.dp, color, CircleShape)
            .background(if (active) color else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(active, enter = checkEnter, exit = checkExit) {
            AnimatedCheckMark(RollPalette.OnDark, size = 13.dp)
        }
    }
}

private fun sanitizeSignature(input: String): String {
    val noBreaks = input.replace('\n', ' ').replace('\r', ' ')
    var count = 0
    val sb = StringBuilder(noBreaks.length)
    var i = 0
    while (i < noBreaks.length && count < 32) {
        val cp = noBreaks.codePointAt(i)
        sb.appendCodePoint(cp)
        i += Character.charCount(cp)
        count++
    }
    return sb.toString()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SignaturePanel(spec: FrameSpec, change: (FrameSpec) -> Unit) {
    val context = LocalContext.current
    val book = remember(context) { SignatureBook(context.applicationContext) }
    var savedList by remember(book) { mutableStateOf(book.list()) }
    var editingTarget by remember { mutableStateOf<SavedSignature?>(null) }
    var addingNew by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<SavedSignature?>(null) }

    val currentName = spec.signature.trim()
    val hasActiveSignature = currentName.isNotEmpty()
    val currentSaved = remember(savedList, currentName) {
        savedList.firstOrNull { it.name == currentName }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 顶部行：显示签名开关 + 编辑当前 + 新增签名
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val toggleTouch = remember { MutableInteractionSource() }
            val visibleChecked = spec.showSignature && hasActiveSignature
            Row(
                modifier = Modifier
                    .pressFeedback(toggleTouch)
                    .clip(CircleShape)
                    .background(if (visibleChecked) RollPalette.AccentSoft else RollPalette.Paper)
                    .selectable(
                        selected = visibleChecked,
                        enabled = hasActiveSignature,
                        interactionSource = toggleTouch,
                        indication = null,
                        role = Role.Checkbox
                    ) {
                        val next = !spec.showSignature
                        book.setVisible(next)
                        change(spec.copy(showSignature = next))
                    }
                    .padding(start = 8.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                MarkCheck(visibleChecked)
                Text(
                    text = "显示签名",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (visibleChecked) RollPalette.Accent else if (hasActiveSignature) RollPalette.Ink
                    else RollPalette.InkMuted
                )
            }

            Spacer(Modifier.weight(1f))

            if (currentSaved != null) {
                val manageTouch = remember { MutableInteractionSource() }
                Surface(
                    onClick = { editingTarget = currentSaved },
                    interactionSource = manageTouch,
                    shape = CircleShape,
                    color = RollPalette.Paper,
                    border = BorderStroke(0.75.dp, RollPalette.Border),
                    modifier = Modifier.pressFeedback(manageTouch)
                ) {
                    Text(
                        text = "管理",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = RollPalette.InkSecondary,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }

            val addTouch = remember { MutableInteractionSource() }
            Surface(
                onClick = { addingNew = true },
                interactionSource = addTouch,
                shape = CircleShape,
                color = RollPalette.Ink,
                contentColor = RollPalette.OnDark,
                modifier = Modifier.pressFeedback(addTouch)
            ) {
                Text(
                    text = "新增签名",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // 已保存签名列表：点击立刻切换并置顶，长按或点右侧「×」管理/删除
        if (savedList.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                savedList.forEach { item ->
                    val selected = item.name == currentName && spec.showSignature
                    val touch = remember { MutableInteractionSource() }
                    val bg by animateColorAsState(
                        if (selected) RollPalette.AccentSoft else RollPalette.Paper,
                        tween(145), label = "saved sig bg"
                    )
                    val borderTint by animateColorAsState(
                        if (selected) RollPalette.Accent else RollPalette.Border,
                        tween(145), label = "saved sig border"
                    )
                    val chipShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .pressFeedback(touch)
                            .clip(chipShape)
                            .background(bg)
                            .border(0.85.dp, borderTint, chipShape)
                            .combinedClickable(
                                interactionSource = touch,
                                indication = null,
                                role = Role.RadioButton,
                                onClick = {
                                    savedList = book.save(item)
                                    book.setVisible(true)
                                    change(spec.copy(signature = item.name, font = item.font, showSignature = true))
                                },
                                onLongClick = { editingTarget = item }
                            )
                            .padding(start = 11.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.name,
                            color = if (selected) RollPalette.Accent else RollPalette.Ink,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { confirmDelete = item }
                                .semantics { contentDescription = "删除签名 ${item.name}" },
                            contentAlignment = Alignment.Center
                        ) {
                            RollIcons.Close(
                                color = if (selected) RollPalette.Accent.copy(alpha = 0.72f) else RollPalette.InkMuted,
                                size = 11.dp
                            )
                        }
                    }
                }
            }
        }

        // 7 款字体水平滑动预览：实时预览用户实际签名
        SignatureFontStrip(
            selected = spec.font,
            previewText = currentName,
            onSelect = { face ->
                if (hasActiveSignature) {
                    val updated = SavedSignature(currentName, face)
                    savedList = book.save(updated)
                    book.setVisible(true)
                    change(spec.copy(font = face, showSignature = true))
                } else {
                    change(spec.copy(font = face))
                }
            }
        )
    }

    // 新增 / 编辑弹窗：临时值编辑，取消不写，保存立刻生效
    if (addingNew || editingTarget != null) {
        val editing = editingTarget
        SignatureEditorDialog(
            initialName = editing?.name.orEmpty(),
            initialFont = editing?.font ?: SignatureFont.WEN_KAI,
            isEditing = editing != null,
            onDismiss = {
                addingNew = false
                editingTarget = null
            },
            onDelete = if (editing != null) {
                {
                    editingTarget = null
                    confirmDelete = editing
                }
            } else null,
            onSave = { name, font ->
                val cleaned = sanitizeSignature(name).trim()
                if (cleaned.isNotEmpty()) {
                    val saved = SavedSignature(cleaned, font)
                    savedList = book.save(saved, replacing = editing?.name)
                    book.setVisible(true)
                    change(spec.copy(signature = cleaned, font = font, showSignature = true))
                }
                addingNew = false
                editingTarget = null
            }
        )
    }

    confirmDelete?.let { target ->
        Dialog(
            onDismissRequest = { confirmDelete = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = RollPalette.Paper,
                border = BorderStroke(0.8.dp, RollPalette.Border),
                modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .widthIn(max = 380.dp)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(vertical = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "删除签名「${target.name}」？",
                            color = RollPalette.Ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.End)
                    ) {
                        Surface(
                            onClick = { confirmDelete = null },
                            shape = CircleShape,
                            color = RollPalette.Surface,
                            border = BorderStroke(0.8.dp, RollPalette.Border)
                        ) {
                            Text(
                                text = "取消",
                                color = RollPalette.InkSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        Surface(
                            onClick = {
                                val nextList = book.remove(target.name)
                                savedList = nextList
                                if (currentName == target.name) {
                                    val fallback = nextList.firstOrNull()
                                    if (fallback != null) {
                                        change(spec.copy(signature = fallback.name, font = fallback.font))
                                    } else {
                                        book.setVisible(false)
                                        change(spec.copy(signature = "", showSignature = false))
                                    }
                                }
                                confirmDelete = null
                            },
                            shape = CircleShape,
                            color = RollPalette.Error
                        ) {
                            Text(
                                text = "删除",
                                color = RollPalette.OnDark,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignatureFontStrip(
    selected: SignatureFont,
    previewText: String,
    onSelect: (SignatureFont) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        SignatureFont.entries.forEach { face ->
            val active = selected == face
            val touch = remember { MutableInteractionSource() }
            val fontFamily = remember(face) { FontFamily(Font(face.fontRes)) }
            val bg by animateColorAsState(
                if (active) RollPalette.AccentSoft else RollPalette.Surface,
                tween(150), label = "font bg"
            )
            val stroke by animateColorAsState(
                if (active) RollPalette.Accent else RollPalette.Border,
                tween(150), label = "font border"
            )
            val sampleScale = animateFloatAsState(
                if (active) 1.05f else 1f,
                spring(dampingRatio = 0.65f, stiffness = 500f), label = "font sample"
            )
            val display = previewText.ifBlank { face.sample }
            val shape = RoundedCornerShape(15.dp)
            Box(
                modifier = Modifier
                    .widthIn(min = 96.dp, max = 148.dp)
                    .heightIn(min = 54.dp)
                    .pressFeedback(touch)
                    .clip(shape)
                    .background(bg)
                    .border(1.dp, stroke, shape)
                    .selectable(active, interactionSource = touch, indication = null, role = Role.RadioButton) {
                        onSelect(face)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = display,
                    fontFamily = fontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = if (face == SignatureFont.VIBES || face == SignatureFont.SACRAMENTO) 18.sp else 20.sp,
                    color = if (active) RollPalette.Accent else RollPalette.Ink,
                    modifier = Modifier.graphicsLayer {
                        scaleX = sampleScale.value
                        scaleY = sampleScale.value
                    }
                )
            }
        }
    }
}

@Composable
private fun SignatureEditorDialog(
    initialName: String,
    initialFont: SignatureFont,
    isEditing: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (String, SignatureFont) -> Unit
) {
    var draftName by remember(initialName) { mutableStateOf(sanitizeSignature(initialName)) }
    var draftFont by remember(initialFont) { mutableStateOf(initialFont) }
    val focus = LocalFocusManager.current
    val cleaned = draftName.trim()
    val canSave = cleaned.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = RollPalette.Paper,
            border = BorderStroke(0.8.dp, RollPalette.Border),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .imePadding()
                .navigationBarsPadding()
                .padding(vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isEditing) "编辑签名" else "新增签名",
                        color = RollPalette.Ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    RollCircleIconButton(
                        onClick = onDismiss,
                        size = 32.dp,
                        modifier = Modifier.semantics { contentDescription = "关闭" }
                    ) {
                        RollIcons.Close(RollPalette.Ink, size = 14.dp)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(RollPalette.Surface)
                            .border(0.85.dp, RollPalette.BorderStrong, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = draftName,
                            onValueChange = { draftName = sanitizeSignature(it) },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = RollSans, fontSize = 15.sp, color = RollPalette.Ink),
                            cursorBrush = SolidColor(RollPalette.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                focus.clearFocus()
                                if (canSave) onSave(cleaned, draftFont)
                            }),
                            decorationBox = { inner ->
                                if (draftName.isEmpty()) {
                                    Text("输入姓名或签名", fontSize = 14.sp, color = RollPalette.InkMuted)
                                }
                                inner()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "签名内容" }
                        )
                    }

                    SignatureFontStrip(
                        selected = draftFont,
                        previewText = cleaned,
                        onSelect = { draftFont = it }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onDelete != null) {
                        Surface(
                            onClick = onDelete,
                            shape = CircleShape,
                            color = RollPalette.ErrorSoft
                        ) {
                            Text(
                                text = "删除",
                                color = RollPalette.Error,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = onDismiss,
                        shape = CircleShape,
                        color = RollPalette.Surface,
                        border = BorderStroke(0.8.dp, RollPalette.Border)
                    ) {
                        Text(
                            text = "取消",
                            color = RollPalette.InkSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        onClick = { if (canSave) onSave(cleaned, draftFont) },
                        enabled = canSave,
                        shape = CircleShape,
                        color = if (canSave) RollPalette.Ink else RollPalette.SurfacePressed
                    ) {
                        Text(
                            text = "保存",
                            color = if (canSave) RollPalette.OnDark else RollPalette.InkMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
