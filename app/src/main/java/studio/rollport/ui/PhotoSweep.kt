package studio.rollport.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.rollport.PhotoRange
import studio.rollport.Shot
import kotlin.math.abs

private fun LazyGridState.photoAt(p: Offset) = layoutInfo.visibleItemsInfo.firstOrNull { tile ->
    tile.key is Long && p.x >= tile.offset.x && p.x < tile.offset.x + tile.size.width &&
        p.y >= tile.offset.y && p.y < tile.offset.y + tile.size.height
}

private class Sweep(val range: PhotoRange, val edge: Float, val bottom: Float) {
    var point = Offset.Zero
    private var previous: Long? = null

    fun move(grid: LazyGridState, position: Offset, onChange: (Set<Long>) -> Unit) {
        point = position
        val clamped = Offset(point.x.coerceIn(0f, (grid.layoutInfo.viewportSize.width - 1f).coerceAtLeast(0f)),
            point.y.coerceIn(1f, bottom))
        val end = grid.photoAt(clamped)?.key as? Long ?: return
        if (previous != end) {
            previous = end
            onChange(range.through(end))
        }
    }
}

/** Sweep across a row, or drag from a checkmark / long press in either direction.
 * A normal vertical swipe still scrolls. A second finger hands the gesture to pinch. */
@Composable
internal fun Modifier.photoSweep(
    grid: LazyGridState, sidePadding: Dp, shots: List<Shot>, selecting: Boolean,
    selected: Set<Long>, onChange: (Set<Long>) -> Unit
): Modifier {
    val latestShots by rememberUpdatedState(shots)
    val latestSelected by rememberUpdatedState(selected)
    val enabled by rememberUpdatedState(selecting)
    val update by rememberUpdatedState(onChange)
    var sweep by remember(grid) { mutableStateOf<Sweep?>(null) }

    LaunchedEffect(grid, sweep) {
        val drag = sweep ?: return@LaunchedEffect
        var last = withFrameNanos { it }
        while (sweep === drag) {
            val now = withFrameNanos { it }
            val dt = (now - last).coerceIn(0, 40_000_000) / 1_000_000_000f
            last = now
            val speed = when {
                drag.point.y < drag.edge -> (drag.point.y - drag.edge) / drag.edge
                drag.point.y > drag.bottom - drag.edge -> (drag.point.y - drag.bottom + drag.edge) / drag.edge
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (speed != 0f && sweep === drag && grid.scrollBy(speed * drag.edge * 13f * dt) != 0f &&
                sweep === drag) drag.move(grid, drag.point, update)
        }
    }

    return pointerInput(grid, sidePadding) {
        val padding = Offset(sidePadding.toPx(), 0f)
        val badge = 33.dp.toPx()
        val edge = 53.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = down.position - padding
            val tile = grid.photoAt(start) ?: return@awaitEachGesture
            val anchor = tile.key as Long
            val original = latestSelected
            val inSelection = enabled
            val onBadge = start.x >= tile.offset.x + tile.size.width - badge && start.y <= tile.offset.y + badge
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.size != 1) {
                        if (sweep != null) update(original)
                        break
                    }
                    val change = event.changes.single()
                    if (!change.pressed) {
                        if (sweep != null) change.consume()
                        break
                    }
                    if (sweep == null) {
                        val delta = change.position - down.position
                        if (delta.getDistance() < viewConfiguration.touchSlop) continue
                        val held = change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                        val verticalScroll = abs(delta.y) > 2f * abs(delta.x)
                        if (!held && (!inSelection || (!onBadge && verticalScroll))) break
                        val ids = latestShots.map { it.id }
                        if (anchor !in ids) break
                        val drag = Sweep(PhotoRange(ids, anchor, original), edge, (size.height - 128.dp.toPx()).coerceAtLeast(edge * 2))
                        sweep = drag
                        drag.move(grid, start, update)
                    }
                    change.consume()
                    sweep?.move(grid, change.position - padding, update)
                }
            } finally {
                sweep = null
            }
        }
    }
}
