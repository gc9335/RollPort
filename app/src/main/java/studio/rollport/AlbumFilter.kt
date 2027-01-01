package studio.rollport

import java.time.LocalDate
import kotlin.math.ceil

internal enum class SaveFilter { ANY, UNSAVED, PARTIAL, SAVED }

internal enum class FileFilter { ANY, JPEG, PAIR, RAW }

internal data class AlbumFilter(
    val text: String = "",
    val status: SaveFilter = SaveFilter.ANY,
    val format: FileFilter = FileFilter.ANY
) {
    val active: Boolean
        get() = text.isNotBlank() || status != SaveFilter.ANY || format != FileFilter.ANY

    fun apply(shots: List<Shot>, saved: Set<Long>): List<Shot> {
        if (!active) return shots
        val terms = text.trim().split(whitespace).filter { it.isNotEmpty() }.map(::SearchTerm)
        return shots.filter { shot ->
            matchesFormat(shot) && matchesStatus(shot, saved) && terms.all { it.matches(shot) }
        }
    }

    private fun matchesFormat(shot: Shot): Boolean = when (format) {
        FileFilter.ANY -> true
        FileFilter.JPEG -> !shot.paired && !shot.cover.raw
        FileFilter.PAIR -> shot.paired
        FileFilter.RAW -> !shot.paired && shot.cover.raw
    }

    private fun matchesStatus(shot: Shot, saved: Set<Long>): Boolean {
        if (status == SaveFilter.ANY) return true
        val coverSaved = shot.cover.id in saved
        val rawSaved = shot.companionRaw?.let { it.id in saved } ?: coverSaved
        return when (status) {
            SaveFilter.ANY -> true
            SaveFilter.UNSAVED -> !coverSaved && !rawSaved
            SaveFilter.PARTIAL -> coverSaved != rawSaved
            SaveFilter.SAVED -> coverSaved && rawSaved
        }
    }
}

private val whitespace = Regex("""[\s\p{Z}]+""")
private val compactDate = Regex("""(\d{4})(?:(\d{2})(\d{2})?)?""")
private val separatedDate = Regex("""(\d{4})[-/](\d{1,2})(?:[-/](\d{1,2}))?""")
private val chineseDate = Regex("""(\d{4})年(?:(\d{1,2})月(?:(\d{1,2})日?)?)?""")

private class SearchTerm(private val value: String) {
    private val parts = (compactDate.matchEntire(value)
        ?: separatedDate.matchEntire(value)
        ?: chineseDate.matchEntire(value))?.groupValues
    private val year = parts?.get(1)?.toInt()
    private val month = parts?.get(2)?.toIntOrNull()
    private val day = parts?.get(3)?.toIntOrNull()

    fun matches(shot: Shot): Boolean =
        shot.cover.name.contains(value, ignoreCase = true) ||
            shot.companionRaw?.name?.contains(value, ignoreCase = true) == true ||
            matchesDate(shot.date)

    private fun matchesDate(date: LocalDate?): Boolean =
        date != null && year == date.year &&
            (month == null || month == date.monthValue) &&
            (day == null || day == date.dayOfMonth)
}

internal fun remainingSeconds(bytes: Long, total: Long, mbps: Double): Long? {
    if (bytes <= 0 || total <= bytes || !mbps.isFinite() || mbps <= 0.0) return null
    val seconds = (total - bytes) / 1_000_000.0 / mbps
    if (!seconds.isFinite() || seconds >= Long.MAX_VALUE.toDouble()) return null
    return ceil(seconds).toLong().coerceAtLeast(1L)
}
