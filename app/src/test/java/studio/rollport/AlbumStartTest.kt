package studio.rollport

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test

class AlbumStartTest {
    @Test fun oneEntryLookaheadKeepsOrderAndCancelsTheReaderWithTheAlbum() = runBlocking {
        val ids = (1000 downTo 1).toList()
        val delta = AlbumDelta(emptyMap(), emptySet(), ids, emptyMap())
        val calls = mutableListOf<Int>()
        val early = delta.entries { id ->
            calls.add(id)
            photo(id, 9)
        }.take(14).toList()
        assertEquals(ids.take(14), early.map { it.first })
        // The tail is probed once to establish direction. No unbounded read ahead.
        assertTrue(calls.size in 15..16)
        val full = delta.entries { id -> photo(id, 9) }.toList()
        assertEquals(ids, full.map { it.first })
    }

    private fun photo(id: Int, day: Int): Photo {
        val stamp = "202612" + day.toString().padStart(2, '0') + "T102030"
        return Photo(id.toLong(), "DSC_$id.JPG", 100, 40, 30, stamp, false)
    }

    @Test fun firstThreeDaysArriveBeforeLongHistoryWithoutDoubleReads() = runBlocking {
        for (reverse in listOf(true, false)) {
            val ids = (1..1500).toList().let { if (reverse) it.reversed() else it }
            val calls = mutableSetOf<Int>()
            val displayed = mutableListOf<Int>()
            val dayProbe = linkedMapOf<String, Int>()
            val delta = AlbumDelta(emptyMap(), emptySet(), ids, mapOf(70 to photo(70, 1)))
            delta.visitPending({ id ->
                assertTrue(calls.add(id))
                photo(id, 1 + (id - 1) / 100)
            }) { id, p ->
                displayed.add(id)
                dayProbe.putIfAbsent(p!!.taken, calls.size)
            }
            assertTrue(70 !in calls)
            assertEquals(1499, calls.size)
            assertEquals((1500 downTo 1477).toList(), displayed.take(24))
            assertEquals(1500, displayed.distinct().size)
            assertEquals(1500, displayed.size)
            assertEquals(15, dayProbe.size)
            assertTrue(dayProbe.values.take(3).max() < 55)
        }
    }

    @Test fun foldersMissingTimesAndUnsortedDatesAreNeverDropped() = runBlocking {
        val ids = (1..300).shuffled(kotlin.random.Random(30))
        val reads = mutableListOf<Int>()
        val visits = mutableListOf<Int>()
        AlbumDelta(emptyMap(), emptySet(), ids, emptyMap()).visitPending({ id ->
            reads.add(id)
            when (id % 5) {
                0 -> null
                1 -> photo(id, 7).copy(taken = "")
                else -> photo(id, id % 20 + 1)
            }
        }) { id, _ -> visits.add(id) }
        assertEquals(ids.sorted(), reads.sorted())
        assertEquals(ids.sorted(), visits.sorted())
    }

    @Test fun splitNikonRangesStayTogetherOnFirstScreen() = runBlocking {
        val ids = (1..100).map { 0x09000000 + it } + (1..100).map { 0x29000000 + it }
        val published = mutableListOf<Int>()
        AlbumDelta(emptyMap(), emptySet(), ids, emptyMap()).visitPending({ photo(it, 24) }) { id, _ ->
            published.add(id)
        }
        assertEquals(200, published.toSet().size)
        assertEquals(200, published.size)
        published.take(24).chunked(2).forEach { assertEquals(0x20000000, it[0] xor it[1]) }
    }

    @Test fun reconnectedAlbumUsesOnlyMissingEntries() = runBlocking {
        val ids = (10..90).toList()
        val visited = mutableListOf<Int>()
        AlbumDelta(mapOf(1 to photo(1, 2)), emptySet(), ids, mapOf(15 to null)).visitPending({
            assertNotEquals(15, it)
            photo(it, 20)
        }) { id, _ -> visited.add(id) }
        assertEquals(ids, visited)
    }
}
