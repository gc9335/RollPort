package studio.rollport

import java.time.LocalDate
import java.time.YearMonth

/** Album snapshots are newest first. Sub-lists preserve pair identity and avoid copying photos. */
internal data class PhotoMonth(val month: YearMonth?, val photos: List<Shot>)
internal data class PhotoDay(val date: LocalDate?, val shots: List<Shot>, val index: Int)

internal fun photoMonths(shots: List<Shot>): List<PhotoMonth> {
    val result = ArrayList<PhotoMonth>()
    var start = 0
    while (start < shots.size) {
        val date = shots[start].date
        var end = start + 1
        while (end < shots.size) {
            val next = shots[end].date
            if (date?.year != next?.year || date?.monthValue != next?.monthValue) break
            end++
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
        var end = start + 1
        while (end < shots.size && shots[end].date == date) end++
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
