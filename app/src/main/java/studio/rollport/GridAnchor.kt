package studio.rollport

import kotlin.math.roundToInt

/**
 * Column changes keep the same item keys and indices. Start at the touched
 * item and walk back only as far as the top of the viewport, including day
 * headings. No list of all preceding rows is needed, even at the end of a card.
 */
internal fun regularGridAnchor(
    sections: List<PhotoDay>,
    grouped: Boolean,
    cols: Int,
    targetId: Long,
    visibleIndex: Int?,
    anchorY: Float,
    relativeY: Float,
    tilePx: Int,
    gapPx: Int,
    headingPx: Int
): Pair<Int, Int>? {
    val header = if (grouped) 1 else 0
    val hint = visibleIndex ?: -1
    var day = if (hint >= 0) sections.dayAt(hint) else -1
    var local = if (day >= 0) hint - sections[day].index - header else -1
    // A refresh or an expanded burst can change the indices during the gesture.
    if (day < 0 || sections[day].shots.getOrNull(local)?.id != targetId) {
        day = 0
        while (day < sections.size) {
            local = sections[day].shots.indexOfFirst { it.id == targetId }
            if (local >= 0) break
            day++
        }
        if (day == sections.size) return null
    }

    val step = tilePx + gapPx
    val within = tilePx * relativeY - anchorY
    if (!grouped) {
        val row = (sections[day].index + local) / cols
        val top = (row * step + within).coerceAtLeast(0f)
        val first = (top / step).toInt()
        return first * cols to (top - first * step).roundToInt()
    }

    var item = sections[day].index + 1 + local / cols * cols
    var offset = within
    while (offset.roundToInt() < 0) {
        val heading = sections[day].index
        when {
            item > heading + 1 -> {
                item -= cols
                offset += step
            }
            item == heading + 1 -> {
                item = heading
                offset += headingPx + gapPx
            }
            day == 0 -> return 0 to 0
            else -> {
                day--
                val previous = sections[day]
                item = previous.index + 1 + previous.shots.lastIndex / cols * cols
                offset += step
            }
        }
    }
    return item to offset.roundToInt()
}
