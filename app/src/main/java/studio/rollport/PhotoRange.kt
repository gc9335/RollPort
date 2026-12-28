package studio.rollport

/** A drag is always relative to the selection at pointer-down, even when reversing. */
internal class PhotoRange(private val ids: List<Long>, start: Long, private val original: Set<Long>) {
    private val anchor = ids.indexOf(start)
    private val choosing = start !in original
    private var previous = anchor

    // Movement normally crosses one or two neighbours, even near the end of a
    // large card. For a jump, expand outwards until the ID is found or exhausted.
    private fun position(id: Long): Int {
        var before = previous
        var after = previous + 1
        while (before >= 0 || after < ids.size) {
            if (before >= 0 && ids[before] == id) return before
            if (after < ids.size && ids[after] == id) return after
            before--
            after++
        }
        return -1
    }

    fun through(id: Long): Set<Long> {
        if (anchor < 0) return original
        val end = position(id)
        if (end < 0) return original
        previous = end
        val range = ids.subList(minOf(anchor, end), maxOf(anchor, end) + 1)
        return if (choosing) original + range else original - range.toHashSet()
    }
}
