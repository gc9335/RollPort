package studio.rollport

import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flow
import java.time.LocalDate

/** Overlap one camera read with indexing, cache commits and saved-file checks.
 * No buffered queue can accumulate ahead of a visible image or a download. */
internal fun AlbumDelta.entries(read: suspend (Int) -> Photo?) = flow {
    visitPending(read) { id, photo -> emit(id to photo) }
}.let { if (pending.size >= 64) it.buffer(0) else it }

/**
 * Start with a screenful, then seed the next two shooting days. Handles are not
 * dates. A probe affects priority only, never eligibility or final album order.
 * The normal pass always consumes every remaining entry, even on unsorted cards.
 */
internal suspend fun AlbumDelta.visitPending(
    read: suspend (Int) -> Photo?,
    publish: suspend (Int, Photo?) -> Unit
) {
    if (pending.size < 64 || reused.isNotEmpty()) {
        for (id in pending) publish(id, if (id in checked) checked[id] else read(id))
        return
    }
    val sampled = checked.toMutableMap()
    suspend fun sample(id: Int): Photo? {
        if (id !in sampled) sampled[id] = read(id)
        return sampled[id]
    }
    val head = sample(pending.first())?.taken.orEmpty()
    val tail = sample(pending.last())?.taken.orEmpty()
    val order = if (head.length >= 8 && tail.length >= 8 && tail > head) pending.asReversed() else pending
    val days = mutableSetOf<LocalDate>()
    val early = mutableSetOf<Int>()
    // Some Nikon catalogues put the two file types in separate ranges. Neither
    // range always contains the JPEG. Bring the companion up beside the first file.
    val nikon = if (order.any { it ushr 24 == 0x09 || it ushr 24 == 0x29 }) order.toHashSet() else null
    suspend fun emit(id: Int) {
        if (!early.add(id)) return
        val photo = sample(id)
        publish(id, photo)
        if (photo != null && !photo.raw) captureTime(photo.taken)?.let { days.add(it.toLocalDate()) }
    }
    suspend fun priority(index: Int) {
        val id = order[index]
        emit(id)
        if (nikon != null && (id ushr 24 == 0x09 || id ushr 24 == 0x29)) {
            val mate = id xor 0x20000000
            if (mate in nikon) emit(mate)
        }
    }
    var cursor = 0
    while (cursor < order.size && early.size < 24) priority(cursor++)
    var remaining = 22
    // Bound the extra latency on slow links. All probes are reused in the full pass.
    while (days.size in 1..2 && cursor < order.size && remaining > 0) {
        val before = days.min()
        var lo = cursor
        var hi = order.lastIndex
        fun date(p: Photo?): LocalDate? = p?.taken?.let(::captureTime)?.toLocalDate()
        val end = date(sample(order[hi])) ?: break
        if (end >= before) break
        while (lo < hi && remaining > 0) {
            val mid = (lo + hi) ushr 1
            remaining--
            val captured = date(sample(order[mid])) ?: break
            if (captured < before) hi = mid else lo = mid + 1
        }
        priority(hi)
        if (hi < order.lastIndex) priority(hi + 1)
        if (days.min() >= before) break
        cursor = hi + 1
    }
    for (id in order) {
        if (id in early) continue
        publish(id, if (id in sampled) sampled[id] else read(id))
    }
}
