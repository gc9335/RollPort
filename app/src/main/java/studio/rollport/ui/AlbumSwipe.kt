package studio.rollport.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import studio.rollport.Shot
import kotlin.math.abs

/** On the tray drag the highlighted tab. In the photo grid swipe through pages. */
@Composable
internal fun Modifier.albumSwipe(
    enabled: Boolean, album: AlbumNavigation, shots: List<Shot>, tray: Boolean = false
): Modifier {
    val latestShots by rememberUpdatedState(shots)
    if (!enabled) return this
    return pointerInput(album, tray) {
        val threshold = if (tray) 21.dp.toPx() else 38.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (album.pinching) return@awaitEachGesture
            if (!tray && (down.position.y >= size.height - 73.dp.toPx() ||
                    down.position.x > size.width - 22.dp.toPx())
            ) return@awaitEachGesture
            val initial = album.period.ordinal
            fun tab(x: Float) = (3f * x / size.width.coerceAtLeast(1)).toInt().coerceIn(0, 2)
            var claimed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (album.pinching || event.changes.size > 1) break
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                if (!claimed) {
                    if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                    if (delta.getDistance() <= viewConfiguration.touchSlop) {
                        if (!change.pressed) break
                        continue
                    }
                    if (abs(delta.x) < abs(delta.y) * 1.35f) break
                    claimed = true
                }
                change.consume()
                if (!change.pressed) {
                    if (abs(delta.x) >= threshold && abs(delta.x) > abs(delta.y)) {
                        val direction = if (delta.x < 0) 1 else -1
                        val target = if (tray && tab(down.position.x) == initial) {
                            val over = tab(change.position.x)
                            if (over == initial) initial - direction else over
                        } else initial + direction
                        Period.entries.getOrNull(target)?.let { album.open(it, latestShots) }
                    }
                    break
                }
            }
        }
    }
}
