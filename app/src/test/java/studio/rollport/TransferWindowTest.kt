package studio.rollport

import org.junit.Assert.*
import org.junit.Test

class TransferWindowTest {
    private val mib = 1L shl 20
    private fun TransferWindow.next() = size(100 * mib)

    @Test fun growsOnlyOnFastCompleteReadsAndCapsTheTail() {
        val w = TransferWindow()
        assertEquals(2 * mib, w.next())
        w.completed(w.next(), w.next(), 400_000_000L)
        assertEquals(4 * mib, w.next())
        w.completed(w.next(), w.next(), 600_000_000L)
        assertEquals(4 * mib, w.next())
        repeat(4) { w.completed(w.next(), w.next(), 200_000_000L) }
        assertEquals(8 * mib, w.next())
        assertEquals(137L, w.size(137))
        w.completed(137L, 137L, 1200L)
        assertEquals(8 * mib, w.next())
        w.completed(w.next(), w.next(), 1_200_000_000L)
        assertEquals(2 * mib, w.next())
    }

    @Test fun shortResponsesDisableLargeRequests() {
        val w = TransferWindow()
        w.completed(w.next(), w.next(), 1)
        w.completed(w.next(), mib, 1)
        repeat(4) {
            assertEquals(2 * mib, w.next())
            w.completed(w.next(), w.next(), 1)
        }
    }

    @Test fun onlySizeCompatibleRejectionsCanBeRetriedOnce() {
        val w = TransferWindow()
        w.completed(w.next(), w.next(), 1)
        for (code in listOf(0x2009, 0x200f, 0x2019)) assertFalse(w.retrySmaller(w.next(), code))
        assertEquals(4 * mib, w.next())
        assertTrue(w.retrySmaller(w.next(), 0x201d))
        assertFalse(w.retrySmaller(w.next(), 0x201d))
        w.completed(w.next(), w.next(), 1)
        assertEquals(2 * mib, w.next())
    }
}
