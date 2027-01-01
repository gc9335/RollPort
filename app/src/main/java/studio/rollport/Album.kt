package studio.rollport

import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class DownloadFormat { JPG, BOTH }

/** PTP uses a fixed uuuuMMdd'T'HHmmss prefix. Keep camera-local time and
 * ignore optional fractional seconds and zone data, as in the original index.
 * Avoid a formatter parse context for every file on a cached reconnect. */
internal fun captureTime(value: String): LocalDateTime? {
    if (value.length < 15 || value[8] != 'T') return null
    for (i in 0..14) if (i != 8 && value[i] !in '0'..'9') return null
    fun pair(i: Int) = (value[i] - '0') * 10 + (value[i + 1] - '0')
    return try {
        LocalDateTime.of(pair(0) * 100 + pair(2), pair(4), pair(6), pair(9), pair(11), pair(13))
    } catch (_: DateTimeException) {
        null
    }
}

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
    // In the two Nikon ranges the high byte identifies a file variant, not
    // capture order. Keep the original handle as a final, unique tie-breaker.
    private fun captureNumber(id: Long) = if (id ushr 24 == 0x29L) id xor 0x20000000L else id
    private val order = compareByDescending<Shot> { it.date }.thenByDescending { it.captured }
        .thenComparator { a, b ->
            val byNumber = captureNumber(b.id).compareTo(captureNumber(a.id))
            if (byNumber != 0) byNumber else b.id.compareTo(a.id)
        }
    private val catalogue = Segment()
    private val newer = Segment()
    // Keep the first published sort key fixed, even if its JPEG later changes
    // the capture time. Incoming, newest-first photos can append before the
    // cached catalogue without shifting or copying any of its blocks.
    private var boundary: Shot? = null

    private companion object { const val BLOCK = 128 }

    // A camera normally lists newest first and sends a JPEG and its NEF together.
    // Share the published prefix, but keep the last capture in the snapshot itself:
    // adding its mate must not change a list already being drawn on another thread.
    private class Snapshot(
        private val blocks: Array<Array<Shot?>>,
        override val size: Int,
        private val last: Shot,
        private val pairs: Int
    ) : AbstractList<Shot>(), RandomAccess {
        override fun get(index: Int): Shot {
            if (index !in indices) throw IndexOutOfBoundsException("index=$index, size=$size")
            return if (index == size - 1) last else checkNotNull(blocks[index / BLOCK][index % BLOCK])
        }

        // StateFlow compares same-sized lists as each NEF arrives. A change in
        // pair count already proves they differ, wherever that NEF was inserted.
        override fun equals(other: Any?): Boolean {
            if (other is Snapshot) {
                if (size != other.size || pairs != other.pairs) return false
                if (blocks === other.blocks) return last == other.last
            }
            return super.equals(other)
        }

        override fun hashCode() = super.hashCode()
    }

    private class JoinedSnapshot(
        private val newer: Snapshot,
        private val catalogue: Snapshot
    ) : AbstractList<Shot>(), RandomAccess {
        override val size = newer.size + catalogue.size

        override fun get(index: Int): Shot =
            if (index < newer.size) newer[index] else catalogue[index - newer.size]

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other is JoinedSnapshot) {
                if (size != other.size) return false
                if (newer.size == other.newer.size)
                    return newer == other.newer && catalogue == other.catalogue
            }
            return super.equals(other)
        }

        override fun hashCode() = super.hashCode()
    }

    private class Segment {
        val ordered = ArrayList<Shot>()
        var blocks = emptyArray<Array<Shot?>>()
        var sharedCount = 0
        var pairCount = 0
        var published: Snapshot? = null
    }

    private fun Segment.invalidateFrom(index: Int) {
        published = null
        // Out-of-order capture: keep only complete blocks preceding the insertion.
        if (index < sharedCount) {
            blocks = blocks.copyOfRange(0, index / BLOCK)
            sharedCount = blocks.size * BLOCK
        }
    }

    private fun Segment.replace(index: Int, pair: Shot) {
        published = null
        pairCount++
        ordered[index] = pair
        if (index >= sharedCount) return
        // Some bodies enumerate every JPEG before the corresponding RAW range.
        // Copy just the changed block, leaving all earlier screens untouched.
        val part = index / BLOCK
        blocks = blocks.copyOf()
        blocks[part] = blocks[part].copyOf()
        blocks[part][index % BLOCK] = pair
    }

    private fun segmentFor(shot: Shot): Segment {
        val split = boundary ?: return catalogue
        return if (order.compare(shot, split) < 0) newer else catalogue
    }

    private fun insert(shot: Shot) {
        segmentFor(shot).insertOrdered(shot)
    }

    private fun Segment.insertOrdered(shot: Shot) {
        if (ordered.isEmpty() || order.compare(ordered.last(), shot) < 0) {
            published = null
            ordered.add(shot)
            if (shot.paired) pairCount++
            return
        }
        val index = ordered.binarySearch(shot, order)
        if (index < 0) {
            invalidateFrom(-index - 1)
            ordered.add(-index - 1, shot)
            if (shot.paired) pairCount++
        }
    }

    fun add(file: Photo): Shot {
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
        if (other != null && other.cover.raw != file.raw && sameCapture(other, file)) {
            singles.remove(matched)
            if (nikon != null) nikonPairs.remove(nikon)
            val segment = segmentFor(other)
            val ordered = segment.ordered
            val index = if (ordered.last() === other) ordered.lastIndex else ordered.binarySearch(other, order)
            val jpeg = if (file.raw) other.cover else file
            val raw = if (file.raw) file else other.cover
            val pair = Shot(other.id, jpeg, raw)
            if (order.compare(other, pair) == 0) segment.replace(index, pair)
            else {
                segment.invalidateFrom(index)
                ordered.removeAt(index)
                insert(pair)
            }
            return pair
        } else {
            val one = Shot(file.id, file)
            singles[key] = one
            if (nikon != null) nikonPairs[nikon] = key
            insert(one)
            return one
        }
    }

    private fun sameCapture(a: Shot, file: Photo): Boolean {
        val x = a.captured
        // The first file already validated this timestamp. Avoid constructing a
        // temporary Shot and parsing it again for the usual matching JPEG + NEF.
        if (x != null && a.cover.taken == file.taken) return true
        val b = Shot(file.id, file)
        val y = b.captured
        // Files from one exposure may straddle a FAT timestamp boundary.
        if (x != null && y != null) return abs(Duration.between(x, y).seconds) <= 2
        return a.date == null || b.date == null || a.date == b.date
    }

    fun snapshot(): List<Shot> {
        if (boundary == null) boundary = catalogue.ordered.firstOrNull()
        val head = newer.snapshotOrNull() ?: return catalogue.snapshotOrNull() ?: emptyList()
        val tail = catalogue.snapshotOrNull() ?: return head
        return JoinedSnapshot(head, tail)
    }

    private fun Segment.snapshotOrNull(): Snapshot? {
        if (ordered.isEmpty()) return null
        published?.let { return it }
        val end = ordered.lastIndex
        val count = (end + BLOCK - 1) / BLOCK
        if (count > blocks.size) {
            val old = blocks
            blocks = Array(count) { old.getOrNull(it) ?: arrayOfNulls(BLOCK) }
        }
        // Only write to positions outside the bounds of every earlier snapshot.
        while (sharedCount < end) {
            blocks[sharedCount / BLOCK][sharedCount % BLOCK] = ordered[sharedCount]
            sharedCount++
        }
        return Snapshot(blocks, ordered.size, ordered.last(), pairCount).also { published = it }
    }
}

/** In a mixed batch JPEG mode must never silently include a large RAW-only shot. */
internal fun downloadQueue(shots: List<Shot>, format: DownloadFormat): List<Photo> {
    if (format == DownloadFormat.JPG) return shots.mapNotNull { it.jpeg }
    // Make every shareable JPEG available before the first large RAW.
    return shots.mapNotNull { it.jpeg } + shots.mapNotNull { it.negative }
}

internal val gridDensities = listOf(2, 3, 5, 8)
