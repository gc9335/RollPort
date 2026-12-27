package studio.rollport

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.abs

enum class DownloadFormat { JPG, BOTH }

private val capturePattern = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

internal fun captureTime(value: String): LocalDateTime? =
    if (value.length < 15) null else runCatching { LocalDateTime.parse(value.take(15), capturePattern) }.getOrNull()

/** The stable ID belongs to the first file discovered. The cover can later change to JPEG. */
@androidx.compose.runtime.Immutable
data class Shot(val id: Long, val cover: Photo, val companionRaw: Photo? = null) {
    val jpeg: Photo? get() = cover.takeUnless { it.raw }
    val negative: Photo? get() = companionRaw ?: cover.takeIf { it.raw }
    val paired: Boolean get() = companionRaw != null
    val captured: LocalDateTime? = captureTime(cover.taken) ?: companionRaw?.let { captureTime(it.taken) }
    val date: LocalDate? = captured?.toLocalDate() ?: if (cover.taken.length == 8)
        runCatching { LocalDate.parse(cover.taken, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull() else null

    fun files(format: DownloadFormat): List<Photo> = when (format) {
        DownloadFormat.JPG -> listOfNotNull(jpeg)
        DownloadFormat.BOTH -> listOfNotNull(cover, companionRaw)
    }

    /** A synthetic STA filename can borrow the paired native stem at publication time.
     * Keep the PTP/cache identity intact for verification and duplicate detection. */
    internal fun publication(photo: Photo): Photo {
        val raw = companionRaw ?: return photo
        if (!photo.staAlias) return photo
        val mate = if (photo.id == raw.id) cover else raw
        val name = if (mate.staAlias) photo.name
            else mate.name.substringBeforeLast('.') + "." + photo.name.substringAfterLast('.')
        return photo.copy(name = name, taken = photo.taken.ifEmpty { mate.taken })
    }
}

/** Build once on the card-reading thread. Publishing a snapshot never mutates earlier screen states. */
internal class ShotIndex {
    private data class Key(val storage: Int, val folder: Int, val stem: String)

    private val singles = HashMap<Key, Shot>()
    private val nikonPairs = HashMap<Long, Key>()
    private val order = compareByDescending<Shot> { it.date }.thenByDescending { it.captured }
        .thenByDescending { it.id }
    private val ordered = ArrayList<Shot>()

    private fun insert(shot: Shot) {
        val index = ordered.binarySearch(shot, order)
        if (index < 0) ordered.add(-index - 1, shot)
    }

    fun add(file: Photo) {
        val key = Key(file.storageId, file.parentId, file.name.substringBeforeLast('.').uppercase(Locale.ROOT))
        // On a Z 30 the JPEG and NEF occupy the same DCF position. STA can expose an
        // identifier for one of them while the other still has its original AP filename.
        val prefix = file.id ushr 24
        // Nikon assigns the two handle ranges according to the camera's recording settings.
        // Identify the format from the file header, regardless of which range was used.
        val nikon = if (prefix == 0x09L || prefix == 0x29L)
            (file.storageId.toLong() shl 32) or (file.id and 0xffffffL) else null
        val companionKey = nikon?.let(nikonPairs::get)
        val matched = companionKey?.takeIf {
            val mate = singles[it]?.cover
            mate != null && mate.raw != file.raw && (mate.staAlias || file.staAlias)
        } ?: key
        val other = singles[matched]
        val one = Shot(file.id, file)
        if (other != null && other.cover.raw != file.raw && sameCapture(other, one)) {
            singles.remove(matched)
            if (nikon != null) nikonPairs.remove(nikon)
            ordered.removeAt(ordered.binarySearch(other, order))
            val jpeg = if (file.raw) other.cover else file
            val raw = if (file.raw) file else other.cover
            insert(Shot(other.id, jpeg, raw))
        } else {
            singles[key] = one
            if (nikon != null) nikonPairs[nikon] = key
            insert(one)
        }
    }

    private fun sameCapture(a: Shot, b: Shot): Boolean {
        val x = a.captured
        val y = b.captured
        // Files from one exposure may straddle a FAT timestamp boundary.
        if (x != null && y != null) return abs(Duration.between(x, y).seconds) <= 2
        return a.date == null || b.date == null || a.date == b.date
    }

    fun snapshot(): List<Shot> = ArrayList(ordered)
}

/** In a mixed batch JPEG mode must never silently include a large RAW-only shot. */
internal fun downloadQueue(shots: List<Shot>, format: DownloadFormat): List<Photo> {
    if (format == DownloadFormat.JPG) return shots.mapNotNull { it.jpeg }
    // Make every shareable JPEG available before the first large RAW.
    return shots.mapNotNull { it.jpeg } + shots.mapNotNull { it.negative }
}

internal val gridDensities = listOf(2, 3, 5, 8)
