package studio.rollport

/** One request at a time. Grow only after a fast, full request and leave a
 * cancellation boundary about once a second on a stable link. */
internal class TransferWindow {
    private val base = 2L shl 20
    private var ceiling = 8L shl 20
    private var next = base

    fun size(remaining: Long) = minOf(next, remaining)

    fun completed(requested: Long, received: Long, elapsedNanos: Long) {
        if (received < requested) {
            if (requested > base) ceiling = base
            next = base
        } else if (requested >= base) {
            next = when {
                elapsedNanos > 1_100_000_000L -> base
                elapsedNanos <= 450_000_000L && requested == next -> minOf(next * 2, ceiling)
                else -> next
            }
        }
    }

    // The response was a complete rejection, with no bytes delivered.
    fun retrySmaller(requested: Long, code: Int): Boolean {
        if (requested <= base || code !in intArrayOf(0x2002, 0x2005, 0x2006, 0x201d)) return false
        ceiling = base
        next = base
        return true
    }
}
