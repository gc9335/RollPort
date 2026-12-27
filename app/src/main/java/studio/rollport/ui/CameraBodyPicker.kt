package studio.rollport.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.rollport.R
import studio.rollport.ZBody
import studio.rollport.ZFamily

private val BodyCardWarmBg = Color(0xFFF9F8F4)
private val BodyCardWarmBorder = Color(0xB8E6E2D8)

@DrawableRes
internal fun ZBody.drawableRes(): Int = when (this) {
    ZBody.Z9 -> R.drawable.rp_camera_z9
    ZBody.Z8 -> R.drawable.rp_camera_z8
    ZBody.Z7II -> R.drawable.rp_camera_z7ii
    ZBody.Z7 -> R.drawable.rp_camera_z7
    ZBody.Z6III -> R.drawable.rp_camera_z6iii
    ZBody.Z6II -> R.drawable.rp_camera_z6ii
    ZBody.Z6 -> R.drawable.rp_camera_z6
    ZBody.Z5IIC -> R.drawable.rp_camera_z5iic
    ZBody.Z5II -> R.drawable.rp_camera_z5ii
    ZBody.Z5 -> R.drawable.rp_camera_z5
    ZBody.ZF -> R.drawable.rp_camera_zf
    ZBody.Z70 -> R.drawable.rp_camera_z70
    ZBody.Z50II -> R.drawable.rp_camera_z50ii
    ZBody.Z50 -> R.drawable.rp_camera_z50
    ZBody.Z30 -> R.drawable.rp_camera_z30
    ZBody.ZFC -> R.drawable.rp_camera_zfc
    ZBody.ZR -> R.drawable.rp_camera_zr
}

internal fun ZFamily.title(): String = when (this) {
    ZFamily.FX -> "全画幅"
    ZFamily.DX -> "APS-C"
    ZFamily.CINEMA -> "电影机"
}

private val BodyPreviewMemory = LruCache<ZBody, ImageBitmap>(ZBody.entries.size)

private suspend fun decodeBodyThumbnail(context: Context, body: ZBody): ImageBitmap? {
    BodyPreviewMemory.get(body)?.let { return it }
    return withContext(Dispatchers.IO) {
        BodyPreviewMemory.get(body)?.let { return@withContext it }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 4
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        }
        val bmp = runCatching {
            BitmapFactory.decodeResource(context.resources, body.drawableRes(), opts)
        }.getOrNull() ?: return@withContext null
        val image = bmp.asImageBitmap()
        BodyPreviewMemory.put(body, image)
        image
    }
}

@Composable
internal fun CameraBodyTrigger(
    body: ZBody,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val touch = remember { MutableInteractionSource() }
    val ink = if (enabled) RollPalette.Ink else RollPalette.InkSecondary
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .pressFeedback(touch)
            .clickable(
                interactionSource = touch,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = "选择机型，当前 ${body.displayName}" }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = body.displayName,
            color = ink,
            fontFamily = RollSans,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) 18.sp else 20.sp,
            letterSpacing = (-0.4).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        DropdownChevron(
            color = if (enabled) RollPalette.InkSecondary else RollPalette.InkMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(if (compact) 13.dp else 14.dp)
        )
    }
}

@Composable
private fun DropdownChevron(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.36f)
            lineTo(w * 0.50f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.36f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = size.minDimension * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun CameraBodyPickerDialog(
    selected: ZBody,
    onSelect: (ZBody) -> Unit,
    onDismiss: () -> Unit
) {
    val families = remember { ZFamily.entries.filter { fam -> ZBody.entries.any { it.family == fam } } }
    var activeFamily by remember(selected) { mutableStateOf(selected.family) }
    var initialSelectionScroll by remember(selected) { mutableStateOf(true) }
    val familyBodies = remember(activeFamily) { ZBody.entries.filter { it.family == activeFamily } }

    val cfg = LocalConfiguration.current
    val isLandscape = cfg.screenWidthDp > cfg.screenHeightDp && cfg.screenHeightDp < 500
    val maxDialogH = (cfg.screenHeightDp - if (isLandscape) 24 else 96).coerceIn(240, 620).dp

    val chooseFamily: (ZFamily) -> Unit = { family ->
        if (family != activeFamily) {
            initialSelectionScroll = false
            activeFamily = family
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = RollPalette.Paper,
            border = BorderStroke(0.8.dp, RollPalette.Border),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth(if (isLandscape) 0.88f else 0.92f)
                .widthIn(max = if (isLandscape) 660.dp else 440.dp)
                .heightIn(max = maxDialogH)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = if (isLandscape) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "选择机型",
                        color = RollPalette.Ink,
                        fontFamily = RollSans,
                        fontSize = if (isLandscape) 16.sp else 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (isLandscape) {
                        FamilySegmentRow(
                            families = families,
                            activeFamily = activeFamily,
                            onSelect = chooseFamily
                        )
                    }
                    RollCircleIconButton(
                        onClick = onDismiss,
                        size = 32.dp,
                        modifier = Modifier.semantics { contentDescription = "关闭机型选择" }
                    ) {
                        RollIcons.Close(RollPalette.Ink, size = 14.dp)
                    }
                }

                if (!isLandscape) {
                    FamilySegmentRow(
                        families = families,
                        activeFamily = activeFamily,
                        onSelect = chooseFamily
                    )
                }

                if (familyBodies.size == 1) {
                    val onlyBody = familyBodies.first()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (isLandscape) 4.dp else 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CameraBodyCard(
                            body = onlyBody,
                            selected = onlyBody == selected,
                            onClick = { onSelect(onlyBody) },
                            modifier = Modifier.widthIn(max = if (isLandscape) 220.dp else 210.dp)
                        )
                    }
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                    ) {
                        val columns = when {
                            maxWidth >= 520.dp -> 4
                            maxWidth >= 380.dp -> 3
                            else -> 2
                        }
                        key(activeFamily) {
                            val selectedPos = familyBodies.indexOf(selected)
                            val selectedRow = if (selectedPos >= 0) selectedPos / columns else 0
                            val scrollThresholdRow = if (isLandscape) 1 else 2
                            val initialIdx = if (
                                initialSelectionScroll &&
                                activeFamily == selected.family &&
                                selectedRow >= scrollThresholdRow
                            ) {
                                selectedRow * columns
                            } else {
                                0
                            }
                            val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = initialIdx)
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columns),
                                state = gridState,
                                contentPadding = PaddingValues(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    items = familyBodies,
                                    key = { it.name },
                                    contentType = { "camera_body" }
                                ) { body ->
                                    CameraBodyCard(
                                        body = body,
                                        selected = body == selected,
                                        onClick = { onSelect(body) }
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

@Composable
private fun FamilySegmentRow(
    families: List<ZFamily>,
    activeFamily: ZFamily,
    onSelect: (ZFamily) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        families.forEach { family ->
            val active = family == activeFamily
            val touch = remember { MutableInteractionSource() }
            val bg by animateColorAsState(
                if (active) RollPalette.AccentSoft else BodyCardWarmBg,
                tween(150),
                label = "family tab bg"
            )
            val tint by animateColorAsState(
                if (active) RollPalette.Accent else RollPalette.InkSecondary,
                tween(150),
                label = "family tab tint"
            )
            val borderTint by animateColorAsState(
                if (active) RollPalette.Accent.copy(alpha = 0.36f) else BodyCardWarmBorder,
                tween(150),
                label = "family tab border"
            )
            Box(
                modifier = Modifier
                    .pressFeedback(touch)
                    .clip(CircleShape)
                    .background(bg, CircleShape)
                    .border(0.8.dp, borderTint, CircleShape)
                    .selectable(
                        selected = active,
                        interactionSource = touch,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(family) }
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = family.title(),
                    color = tint,
                    fontFamily = RollSans,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CameraBodyCard(
    body: ZBody,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val touch = remember { MutableInteractionSource() }
    var preview by remember(body) { mutableStateOf(BodyPreviewMemory.get(body)) }
    LaunchedEffect(body) {
        if (preview == null) {
            preview = decodeBodyThumbnail(context, body)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val bg by animateColorAsState(
        if (selected) RollPalette.AccentSoft else BodyCardWarmBg,
        tween(150),
        label = "body card bg"
    )
    val stroke by animateColorAsState(
        if (selected) RollPalette.Accent else BodyCardWarmBorder,
        tween(150),
        label = "body card border"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .pressFeedback(touch)
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.3.dp else 0.8.dp, stroke, shape)
            .selectable(
                selected = selected,
                interactionSource = touch,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics {
                contentDescription = if (selected) "${body.displayName}，当前机型" else body.displayName
            }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.30f),
            contentAlignment = Alignment.Center
        ) {
            val img = preview
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.72f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(RollPalette.SurfaceSubtle)
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(RollPalette.Accent),
                    contentAlignment = Alignment.Center
                ) {
                    RollIcons.Check(RollPalette.OnDark, size = 11.dp)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = body.label,
            color = if (selected) RollPalette.Accent else RollPalette.Ink,
            fontFamily = RollSans,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
