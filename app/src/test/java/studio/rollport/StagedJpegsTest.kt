package studio.rollport

import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StagedJpegsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun photo(id: Int, size: Long = 6L) = requireNotNull(
        makePhoto(id, "P_$id.JPG", size, 2, 1, "20261227T164200")
    )

    private fun file(length: Long = 6) = tmp.newFile().also { file ->
        RandomAccessFile(file, "rw").use { it.setLength(length) }
    }

    @Test fun returningToANearbyShotReusesOnlyTheExactJpegAndCleansUp() {
        val cache = StagedJpegs()
        val files = (1..4).associateWith { file() }
        for (i in 1..3) assertTrue(cache.retain(photo(i), files.getValue(i)))
        assertEquals(files[1], cache[photo(1)])
        assertNull(cache[photo(1).copy(taken = "20261227T165959")])
        assertTrue(cache.retain(photo(4), files.getValue(4)))
        assertFalse(files.getValue(2).exists())
        assertNull(cache[photo(2)])
        assertEquals(files[1], cache[photo(1)])
        cache.clear()
        assertTrue(files.values.none { it.exists() })
        assertNull(cache[photo(1)])
    }

    @Test fun incompleteAndRawFilesNeverBecomeSaveSources() {
        val cache = StagedJpegs()
        val partial = file(4)
        assertFalse(cache.retain(photo(1), partial))
        assertFalse(cache.retain(photo(2).copy(raw = true), file()))
        assertNull(cache[photo(1)])
        assertTrue(partial.exists())
        val complete = file()
        assertTrue(cache.retain(photo(1), complete))
        complete.writeBytes(byteArrayOf(1, 2))
        assertNull(cache[photo(1)])
        assertFalse(complete.exists())
    }

    @Test fun fileBudgetEvictsTheLeastRecentlyReadImageBeforeThreeSlotsFill() {
        val cache = StagedJpegs()
        val size = 49L shl 20
        val first = file(size)
        val second = file(size)
        assertTrue(cache.retain(photo(1, size), first))
        assertTrue(cache.retain(photo(2, size), second))
        assertFalse(first.exists())
        assertEquals(second, cache[photo(2, size)])
        cache.clear()
    }
}
