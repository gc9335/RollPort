package studio.rollport

/** An entry with a null value is a known non-photo (folder, video, etc.). */
internal data class AlbumDelta(
    val reused: Map<Int, Photo?>,
    val removed: Set<Int>,
    val pending: List<Int>,
    val checked: Map<Int, Photo?>
)

/**
 * PTP handles can be recycled when a card is formatted or changed. Check at most three
 * existing photos per slot before exposing its cached catalogue. Reuse the probes if
 * a slot changed, so even a rebuild never asks for the same metadata twice.
 */
internal suspend fun reconcileAlbum(
    handles: IntArray, previous: Map<Int, Photo?>, probe: suspend (Int) -> Photo?
): AlbumDelta {
    val present = handles.reversed().toCollection(linkedSetOf())
    val checked = mutableMapOf<Int, Photo?>()
    val reused = linkedMapOf<Int, Photo?>()
    val shared = present.filter { it in previous }
    val slots = shared.groupBy { previous[it]?.storageId }
    for ((slot, ids) in slots) {
        if (slot == null) continue
        val samples = linkedSetOf(ids.first(), ids[ids.size / 2], ids.last())
        if (samples.all { id ->
                val actual = probe(id)
                checked[id] = actual
                actual == previous[id]
            }) {
            for (id in ids) reused[id] = previous[id]
        }
    }
    // Files without an image format carry no storage id. Retain them only for a known card.
    if (reused.isNotEmpty() && reused.size == shared.size - slots[null].orEmpty().size) {
        for (id in slots[null].orEmpty()) reused[id] = null
    }
    return AlbumDelta(reused, previous.keys - reused.keys, present.filterNot { it in reused }, checked)
}

internal fun Photo.cacheKey(): String =
    "$storageId|$parentId|$id|$name|$size|$taken|$width|$height"

/** A present but truncated, pending or trashed media entry must not count as a download. */
internal fun verifiedDownloads(
    known: Sequence<Pair<Long, Photo>>,
    query: (List<Long>) -> Map<Long, Long>?,
    fallback: (Photo) -> Boolean
): Set<Long> {
    val saved = mutableSetOf<Long>()
    for (group in known.chunked(256)) {
        val sizes = query(group.map { it.first })
        for ((id, photo) in group) {
            val present = if (sizes != null) sizes[id] == photo.size else fallback(photo)
            if (present) saved.add(photo.id)
        }
    }
    return saved
}

/** A background query may finish after a new photo has been published. Only
 * remove stale marks from the checked snapshot if no write raced that query. */
internal fun reconcileSaved(
    current: Set<Long>, checked: Set<Long>, found: Set<Long>, publishedDuringCheck: Boolean
): Set<Long> {
    val stale = if (publishedDuringCheck) emptySet() else checked - found
    if (stale.isEmpty() && current.containsAll(found)) return current
    return (current - stale) + found
}
