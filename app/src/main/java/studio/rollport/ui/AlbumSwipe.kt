package studio.rollport.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.rollport.Shot
import kotlin.math.abs

/** On the tray drag the highlighted tab. In the photo grid swipe through pages. */
@Composable
internal fun Modifier.albumSwipe(
    enabled: Boolean, album: AlbumNavigation, shots: List<Shot>, tray: Boolean = false
): Modifier {
    val latestShots by rememberUpdatedState(shots)
    val reduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    val scope = rememberCoroutineScope()
    var reboundJob by remember(album, tray) { mutableStateOf<Job?>(null) }
    if (!enabled) return this
    return pointerInput(album, tray) {
        val threshold = if (tray) 21.dp.toPx() else 38.dp.toPx()
        val maxPull = 54.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (album.pinching) return@awaitEachGesture
            if (!tray && (down.position.y >= size.height - 73.dp.toPx() ||
                    down.position.x > size.width - 22.dp.toPx())
            ) return@awaitEachGesture
            val initial = album.period.ordinal
            fun tab(x: Float) = (3f * x / size.width.coerceAtLeast(1)).toInt().coerceIn(0, 2)
            var claimed = false
            var switched = false
            try {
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
                        reboundJob?.cancel()
                    }
                    change.consume()
                    if (!tray && !reduceMotion) {
                        val direction = if (delta.x < 0f) 1 else -1
                        val hasTarget = Period.entries.getOrNull(initial + direction) != null
                        val gain = if (hasTarget) 0.26f else 0.09f
                        album.swipeOffsetPx.floatValue = (delta.x * gain).coerceIn(-maxPull, maxPull)
                    }
                    if (!change.pressed) {
                        if (abs(delta.x) >= threshold && abs(delta.x) > abs(delta.y)) {
                            val direction = if (delta.x < 0) 1 else -1
                            val target = if (tray && tab(down.position.x) == initial) {
                                val over = tab(change.position.x)
                                if (over == initial) initial - direction else over
                            } else initial + direction
                            Period.entries.getOrNull(target)?.let {
                                switched = true
                                album.swipeOffsetPx.floatValue = 0f
                                album.open(it, latestShots)
                            }
                        }
                        break
                    }
                }
            } finally {
                if (!tray && !switched && abs(album.swipeOffsetPx.floatValue) > 0.5f) {
                    val startOffset = album.swipeOffsetPx.floatValue
                    if (reduceMotion) {
                        album.swipeOffsetPx.floatValue = 0f
                    } else {
                        reboundJob?.cancel()
                        reboundJob = scope.launch {
                            animate(
                                initialValue = startOffset,
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f)
                            ) { value, _ ->
                                album.swipeOffsetPx.floatValue = value
                            }
                        }
                    }
                }
            }
        }
    }
}
