package studio.rollport

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Small, exposure-tolerant, spatial RGB comparison. It only affects the calendar covers. */
internal fun similarCover(a: ByteArray, b: ByteArray): Boolean {
    if (a.size != 192 || b.size != a.size) return false
    var bias = 0
    for (i in a.indices) bias += (a[i].toInt() and 255) - (b[i].toInt() and 255)
    bias = (bias / a.size).coerceIn(-20, 20)
    var distance = 0
    var changed = 0
    for (i in a.indices) {
        val difference = abs((a[i].toInt() and 255) - (b[i].toInt() and 255) - bias)
        distance += difference
        if (difference > 43) changed++
    }
    return distance <= 16 * a.size && changed <= 18
}

/** Round-robin over shooting days, then finish all other previews once in gallery order. */
internal class PreviewPlan(private val shots: List<Shot>) {
    private class Day(val date: LocalDate, photos: List<Shot>) {
        val month = YearMonth.from(date)
        val signatures = ArrayList<ByteArray>(3)
        var attempts = 0
        // Sample different parts of the day before trying neighbours in a burst.
        val candidates = sequence {
            val firstJpeg = photos.indexOfFirst { it.jpeg != null }.coerceAtLeast(0)
            val spread = linkedSetOf(firstJpeg, photos.size / 2, photos.lastIndex)
            for (i in spread) yield(photos[i])
            for (i in photos.indices) if (i !in spread) yield(photos[i])
        }.iterator()
    }

    private val days = ArrayDeque<Day>()
    private val examined = HashSet<Long>()
    private var current: Day? = null
    private var bulkIndex = 0
    val covers = mutableMapOf<LocalDate, List<Shot>>()
    val lookingForCover get() = current != null

    init {
        for ((date, group) in shots.groupBy { it.date }) {
            if (date != null) days.addLast(Day(date, group))
        }
    }

    fun next(month: YearMonth?): Shot? {
        while (days.isNotEmpty()) {
            // Give a newly opened month three early passes. A long burst cannot starve later months.
            val index = if (month == null) 0 else days.indexOfFirst {
                it.month == month && it.attempts < 3
            }.coerceAtLeast(0)
            val day = days.removeAt(index)
            if (day.signatures.size == 3 || !day.candidates.hasNext()) continue
            val photo = day.candidates.next()
            day.attempts++
            current = day
            days.addLast(day)
            examined.add(photo.id)
            return photo
        }
        current = null
        while (bulkIndex < shots.size) {
            val shot = shots[bulkIndex++]
            if (shot.id !in examined) return shot
        }
        return null
    }

    fun offer(shot: Shot, signature: ByteArray): Boolean {
        val day = current ?: return false
        if (signature.size != 192 || day.date != shot.date || day.signatures.size >= 3 ||
            covers[day.date]?.any { it.id == shot.id } == true ||
            day.signatures.any { similarCover(it, signature) }) return false
        day.signatures.add(signature)
        covers[day.date] = covers[day.date].orEmpty() + shot
        return true
    }
}

internal const val PREVIEW_LIMIT = 2L shl 30
internal const val STORAGE_RESERVE = 512L shl 20
internal const val MAX_PREVIEW = 1 shl 20

internal fun canPrefetch(bytes: Long, free: Long): Boolean =
    bytes <= PREVIEW_LIMIT - MAX_PREVIEW && free >= STORAGE_RESERVE + MAX_PREVIEW
