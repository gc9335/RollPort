package studio.rollport

/** A drag is always relative to the selection at pointer-down, even when reversing. */
internal class PhotoRange(private val ids: List<Long>, start: Long, private val original: Set<Long>) {
    private val anchor = ids.indexOf(start)
    private val choosing = start !in original

    fun through(id: Long): Set<Long> {
        val end = ids.indexOf(id)
        if (anchor < 0 || end < 0) return original
        val range = ids.subList(minOf(anchor, end), maxOf(anchor, end) + 1)
        return if (choosing) original + range else original - range.toHashSet()
    }
}
