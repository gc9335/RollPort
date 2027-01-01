package studio.rollport

import java.time.LocalDate
import java.time.YearMonth

/** Album snapshots are newest first. Sub-lists preserve pair identity and avoid copying photos. */
internal data class PhotoMonth(val month: YearMonth?, val photos: List<Shot>)
internal data class PhotoDay(val date: LocalDate?, val shots: List<Shot>, val index: Int)

// ShotIndex and all its filtered views keep equal dates contiguous. A single
// long shooting day should not make every incoming file rescan the whole card.
private inline fun groupEnd(start: Int, size: Int, same: (Int) -> Boolean): Int {
    var lo = start + 1
    if (lo == size || !same(lo)) return lo
    if (same(size - 1)) return size
    // Grow the search window in proportion to this group, not to the full album.
    var step = 2
    var hi = minOf(start + step, size - 1)
    while (hi < size - 1 && same(hi)) {
        lo = hi + 1
        step *= 2
        hi = minOf(start + step, size - 1)
    }
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (same(mid)) lo = mid + 1 else hi = mid
    }
    return lo
}

internal fun shotsOnDate(shots: List<Shot>, day: LocalDate): List<Shot> {
    var lo = 0
    var hi = shots.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        val date = shots[mid].date
        if (date != null && date > day) lo = mid + 1 else hi = mid
    }
    if (lo == shots.size || shots[lo].date != day) return emptyList()
    val end = groupEnd(lo, shots.size) { shots[it].date == day }
    return shots.subList(lo, end)
}

internal fun photoMonths(shots: List<Shot>): List<PhotoMonth> {
    val result = ArrayList<PhotoMonth>()
    var start = 0
    while (start < shots.size) {
        val date = shots[start].date
        val end = groupEnd(start, shots.size) {
            val next = shots[it].date
            date?.year == next?.year && date?.monthValue == next?.monthValue
        }
        result.add(PhotoMonth(date?.let(YearMonth::from), shots.subList(start, end)))
        start = end
    }
    return result
}

internal fun photoDays(shots: List<Shot>, headings: Boolean): List<PhotoDay> {
    val days = ArrayList<PhotoDay>()
    var start = 0
    while (start < shots.size) {
        val date = shots[start].date
        val end = groupEnd(start, shots.size) { shots[it].date == date }
        val index = if (headings) start + days.size else start
        days.add(PhotoDay(date, shots.subList(start, end), index))
        start = end
    }
    return days
}

internal fun List<PhotoDay>.dayAt(item: Int): Int {
    if (isEmpty()) return -1
    val hit = binarySearchBy(item) { it.index }
    return if (hit >= 0) hit else (-hit - 2).coerceAtLeast(0)
}
