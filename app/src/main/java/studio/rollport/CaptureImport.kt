package studio.rollport

import java.io.IOException

/** A confirmation is tied to this connection, exact original files and selected folder. */
class NefPlan internal constructor(
    internal val session: Int,
    internal val source: List<Shot>,
    internal val batch: ImportBatch?,
    val total: Int,
    val destination: String
) {
    val count: Int = batch?.files?.size ?: 0
    val bytes: Long = batch?.files?.sumOf { it.size } ?: 0L
}

internal fun Shot.nef(): Photo? = negative?.takeIf { it.name.endsWith(".nef", ignoreCase = true) }

/** Never derive this list from the current tab, search results or visible burst covers. */
internal fun planNef(
    session: Int, identity: String, folder: String?, label: String, shots: List<Shot>, saved: Set<Long>
): NefPlan {
    val missing = shots.filter { shot -> shot.nef()?.let { it.id !in saved } == true }
    val batch = ImportBatch.create(identity, folder, missing, DownloadFormat.BOTH) { it.raw }
    return NefPlan(session, shots, batch, shots.count { it.nef() != null }, label)
}

/**
 * Baseline is sampled from the device at opt-in, not from a possibly old album.
 * Only newly observed handles are eligible. A late companion must not pull an
 * earlier exposure into the queue or import its JPEG twice.
 */
internal class LiveInbox(initial: Set<Int>, val mode: LiveMode) {
    private val baseline = initial
    private var seen = initial
    private val waiting = linkedMapOf<Int, Long>()
    val hasPending: Boolean get() = waiting.isNotEmpty()

    fun observe(handles: Set<Int>, now: Long = 0L) {
        if (!handles.containsAll(seen)) throw IOException("存储卡内容已变化，请刷新后重新开启边拍边传")
        for (id in handles) if (id !in seen) waiting[id] = now
        seen = handles
    }

    fun resolved(updates: Map<Int, Photo?>) {
        for ((id, photo) in updates) {
            if (photo == null || photo.raw && mode != LiveMode.BOTH) waiting.remove(id)
        }
    }

    fun next(identity: String, folder: String?, shots: List<Shot>, now: Long = Long.MAX_VALUE): ImportBatch? {
        if (waiting.isEmpty() || mode == LiveMode.OFF) return null
        val fresh = ArrayList<Shot>()
        var unmatched = waiting.size
        for (shot in shots) {
            val cover = shot.cover.id.toInt()
            val mate = shot.companionRaw?.id?.toInt()
            if (cover !in waiting && mate !in waiting) continue
            if (cover in waiting) unmatched--
            if (mate in waiting) unmatched--
            if (cover in baseline || mate in baseline) {
                waiting.remove(cover)
                if (mate != null) waiting.remove(mate)
            } else if (shot.jpeg != null || now - waiting.getValue(cover) >= 1200L) {
                // A body may list RAW before its JPEG. Give it a chance to publish
                // the pair, without making RAW-only exposures wait indefinitely.
                fresh.add(shot)
            }
            if (unmatched == 0) break
        }
        val format = if (mode == LiveMode.BOTH) DownloadFormat.BOTH else DownloadFormat.JPG
        return ImportBatch.create(identity, folder, fresh, format) { it.id.toInt() in waiting }
    }

    // Only after handoff to the persistent import journal. Failures stop automatic import.
    fun submitted(batch: ImportBatch) {
        for (photo in batch.files) waiting.remove(photo.id.toInt())
    }
}
