package studio.rollport.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import studio.rollport.PhotoDay
import studio.rollport.Shot

internal data class PinchGhostTile(
    val image: ImageBitmap?,
    val backdrop: TileBackdrop?,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

internal data class PinchGhostSnapshot(
    val id: Int,
    val tiles: List<PinchGhostTile>,
    val cornerRadiusPx: Float,
    val startScale: Float,
    val endScale: Float,
    val origin: TransformOrigin,
    val durationMs: Int
)

/**
 * 仅从当前视口可见照片与内存缩略图缓存捕获轻量旧帧引用（不请求相机、不解码、不新建大 Bitmap、不绘制标题）。
 * 缓存命中不足时直接放弃，回退为纯新网格沉降。
 */
internal fun capturePinchGhostSnapshot(
    id: Int,
    grid: LazyGridState,
    sections: List<PhotoDay>,
    shots: List<Shot>,
    grouped: Boolean,
    session: Int,
    cache: RollMediaCache,
    oldCols: Int,
    startPadPx: Float,
    density: Density,
    startScale: Float,
    endScale: Float,
    origin: TransformOrigin,
    durationMs: Int
): PinchGhostSnapshot? {
    val info = grid.layoutInfo
    val viewH = info.viewportSize.height
    if (viewH <= 0 || info.visibleItemsInfo.isEmpty()) return null

    val tiles = ArrayList<PinchGhostTile>(info.visibleItemsInfo.size)
    var hitCount = 0
    for (item in info.visibleItemsInfo) {
        val shotId = item.key as? Long ?: continue
        val top = item.offset.y.toFloat()
        val h = item.size.height.toFloat()
        if (h <= 1f || top + h <= 0f || top >= viewH) continue
        val w = item.size.width.toFloat()
        if (w <= 1f) continue

        val shot = resolveShotByIndex(sections, shots, grouped, item.index, shotId) ?: continue
        val bmp = cache.getThumb(session, shot, dense = false)
            ?: cache.getThumb(session, shot, dense = true)
        if (bmp != null) hitCount++
        tiles.add(
            PinchGhostTile(
                image = bmp?.asImageBitmap(),
                backdrop = bmp?.let { sampleTileBackdrop(it) },
                left = item.offset.x.toFloat() + startPadPx,
                top = top,
                width = w,
                height = h
            )
        )
    }
    if (tiles.isEmpty() || hitCount * 2 < tiles.size) return null

    val cornerDp = when {
        oldCols <= 2 -> 12.dp
        oldCols == 3 -> 7.dp
        oldCols <= 5 -> 4.dp
        else -> 2.dp
    }
    val cornerRadiusPx = with(density) { cornerDp.toPx() }
    return PinchGhostSnapshot(
        id = id,
        tiles = tiles,
        cornerRadiusPx = cornerRadiusPx,
        startScale = startScale,
        endScale = endScale,
        origin = origin,
        durationMs = durationMs
    )
}

private fun resolveShotByIndex(
    sections: List<PhotoDay>,
    shots: List<Shot>,
    grouped: Boolean,
    itemIndex: Int,
    shotId: Long
): Shot? {
    if (!grouped) {
        val direct = shots.getOrNull(itemIndex)
        if (direct != null && direct.id == shotId) return direct
        return shots.firstOrNull { it.id == shotId }
    }
    if (sections.isEmpty()) return null
    var lo = 0
    var hi = sections.lastIndex
    var secIdx = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (sections[mid].index <= itemIndex) {
            secIdx = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    val part = sections[secIdx]
    val local = itemIndex - part.index - 1
    val candidate = part.shots.getOrNull(local)
    if (candidate != null && candidate.id == shotId) return candidate
    return part.shots.firstOrNull { it.id == shotId }
}

/**
 * 纯绘制、不拦截触摸的跨列旧帧快速淡出层（95–130ms）：
 * 仅对已捕获的可见图块做居中 Crop 裁剪与圆角绘制，复用单一 Path 零逐帧分配。
 */
@Composable
internal fun PinchGhostOverlay(
    snapshot: PinchGhostSnapshot,
    progress: () -> Float,
    modifier: Modifier = Modifier
) {
    val outerClipPath = remember { Path() }
    val innerClipPath = remember { Path() }
    Canvas(
        modifier = modifier
            .clipToBounds()
            .graphicsLayer {
                val t = progress().coerceIn(0f, 1f)
                val fade = (1f - t).coerceIn(0f, 1f)
                alpha = fade
                val s = snapshot.startScale + (snapshot.endScale - snapshot.startScale) * t
                transformOrigin = snapshot.origin
                scaleX = s
                scaleY = s
            }
    ) {
        // 柔和暖纸底随旧帧一起淡出，避免旧图缝隙过早透出新图重影，同时不绘制旧标题
        drawRect(color = RollPalette.Paper.copy(alpha = 0.90f))
        val radius = CornerRadius(snapshot.cornerRadiusPx, snapshot.cornerRadiusPx)
        for (tile in snapshot.tiles) {
            val img = tile.image
            val backdrop = tile.backdrop
            if (img != null && backdrop != null && img.width > 0 && img.height > 0) {
                drawFittedPhotoTile(
                    image = img,
                    backdrop = backdrop,
                    left = tile.left,
                    top = tile.top,
                    width = tile.width,
                    height = tile.height,
                    outerCornerPx = snapshot.cornerRadiusPx,
                    clipPath = innerClipPath,
                    outerClipPath = outerClipPath
                )
            } else {
                outerClipPath.rewind()
                outerClipPath.addRoundRect(
                    RoundRect(
                        rect = Rect(tile.left, tile.top, tile.left + tile.width, tile.top + tile.height),
                        cornerRadius = radius
                    )
                )
                clipPath(outerClipPath) {
                    drawRect(
                        color = RollPalette.SurfaceSubtle,
                        topLeft = Offset(tile.left, tile.top),
                        size = Size(tile.width, tile.height)
                    )
                }
            }
        }
    }
}
