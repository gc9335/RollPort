package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AlbumTest {
    private fun photo(id: Long, name: String, clock: String = "20261226T143000", folder: Int = 2, card: Int = 1) =
        requireNotNull(makePhoto(id.toInt(), name, 100, 5568, 3712, clock, card, folder))

    private fun group(vararg files: Photo) = ShotIndex().run {
        files.forEach(::add)
        snapshot()
    }

    @Test fun publishedListsSurviveAppendsEarlyAndLatePairsAndChangesInOrder() {
        val index = ShotIndex()
        val history = mutableListOf<Pair<List<Shot>, List<Shot>>>()
        val files = (220 downTo 1).flatMap { number ->
            val jpeg = photo(number * 2L, "IMG_$number.JPG")
            val raw = photo(number * 2L + 1, "IMG_$number.NEF")
            when (number % 4) {
                0 -> listOf(raw, jpeg)
                1 -> listOf(jpeg, raw)
                2 -> listOf(raw)
                else -> listOf(jpeg)
            }
        } + (2..220 step 4).map { photo(it * 2L, "IMG_$it.JPG") } +
            listOf(photo(800, "IMG_800.JPG"), photo(777, "IMG_777.JPG", "20261228T000000"))
        for (file in files) {
            index.add(file)
            val snapshot = index.snapshot()
            assertEquals(snapshot, index.snapshot())
            history.add(snapshot to snapshot.toList())
        }
        for ((published, copy) in history) {
            assertEquals(copy, published)
            assertEquals(published, copy)
            assertEquals(copy.hashCode(), published.hashCode())
            assertEquals(copy.drop(1), published.subList(1, published.size))
            assertThrows(IndexOutOfBoundsException::class.java) { published[published.size] }
        }
        assertEquals(222, index.snapshot().size)
        assertEquals(777L, index.snapshot().first().id)
        assertEquals(165, index.snapshot().count { it.paired })
    }

    @Test fun entireRawRangeCanArriveAfterTheJpegsWithoutChangingOldPages() {
        val files = (509 downTo 1).map { photo(it.toLong(), "J_$it.JPG") }
        val index = ShotIndex()
        files.forEach(index::add)
        val original = index.snapshot()
        var before = original
        for ((i, jpg) in files.withIndex()) {
            index.add(jpg.copy(id = jpg.id + 1000, name = jpg.name.dropLast(3) + "NEF", raw = true))
            val after = index.snapshot()
            assertNotEquals(before, after)
            assertFalse(before[i].paired)
            assertTrue(after[i].paired)
            assertEquals(jpg.id, after[i].id)
            before = after
        }
        assertTrue(original.none { it.paired })
        assertTrue(before.all { it.paired })
        assertEquals(files, before.map { it.jpeg })
    }

    @Test fun laterJpegCanChangeSortOrderAcrossTheDayBoundary() {
        val index = ShotIndex()
        index.add(photo(4, "A.NEF", "20261224T235959"))
        index.add(photo(2, "B.JPG", "20261225T000000"))
        index.add(photo(1, "C.JPG", "20261221T100000"))
        val before = index.snapshot()
        index.add(photo(6, "A.JPG", "20261225T000001"))
        assertEquals(listOf(4L, 2L, 1L), index.snapshot().map { it.id })
        assertEquals(LocalDate.of(2026, 12, 25), index.snapshot().first().date)
        assertEquals(listOf(2L, 4L, 1L), before.map { it.id })
        assertNull(before[1].jpeg)
    }

    @Test fun oneTileForAPairInEitherOrderWithStableIdAndJpegCover() {
        val raw = photo(1, "_DSC0101.NEF")
        val jpg = photo(2, "_dsc0101.JpG")
        for (order in listOf(listOf(raw, jpg), listOf(jpg, raw))) {
            val index = ShotIndex()
            index.add(order.first())
            val first = index.snapshot().single()
            index.add(order.last())
            val shot = index.snapshot().single()
            assertFalse(first.paired)
            assertEquals(first.id, shot.id)
            assertEquals(jpg, shot.cover)
            assertEquals(raw, shot.negative)
            assertEquals(listOf(jpg), shot.files(DownloadFormat.JPG))
            assertEquals(listOf(jpg, raw), shot.files(DownloadFormat.BOTH))
        }
    }

    @Test fun rangeRestoresTheOriginalSelectionThroughLongJumpsAndReversals() {
        val ids = (1000L downTo 1L).toList()
        for (original in listOf(setOf(992L, 1L), (20L..100L).toSet())) {
            val range = PhotoRange(ids, 50L, original)
            for (end in listOf(50L, 51L, 53L, 49L, 2L, 998L, 0L, 1L, 1000L, 50L)) {
                val segment = minOf(50L, end)..maxOf(50L, end)
                val expected = when {
                    end !in ids -> original
                    50L in original -> original - segment.toSet()
                    else -> original + segment
                }
                assertEquals(expected, range.through(end))
            }
        }
        assertEquals(setOf(1L), PhotoRange(ids, -1, setOf(1L)).through(3L))
    }

    @Test fun noCollisionAcrossFoldersCardsDatesOrDuplicateFormats() {
        val raw = photo(1, "DSC_0001.NEF")
        assertEquals(2, group(raw, photo(2, "DSC_0001.JPG", folder = 7)).size)
        assertEquals(2, group(raw, photo(2, "DSC_0001.JPG", card = 7)).size)
        assertEquals(2, group(raw, photo(2, "DSC_0001.JPG", "20261227T143000")).size)
        assertEquals(2, group(raw, photo(2, "DSC_0001.NEF")).size)
        assertEquals(2, group(raw, photo(2, "DSC_0002.JPG")).size)
        assertEquals(1, group(raw, photo(2, "DSC_0001.JPEG", "20261226T143002")).size)
    }

    @Test fun jpgDefaultSkipsRawOnlyAndDualQueuePrioritizesJpegs() {
        val raw = photo(1, "DSC_0001.NEF")
        val jpg = photo(2, "DSC_0001.JPG")
        val singleRaw = photo(3, "DSC_0002.NEF")
        val singleJpg = photo(4, "DSC_0003.JPG")
        val shots = group(raw, jpg, singleRaw, singleJpg)
        assertEquals(3, shots.size)
        assertEquals(listOf(singleJpg, jpg), downloadQueue(shots, DownloadFormat.JPG))
        assertEquals(listOf(singleJpg, jpg, singleRaw, raw), downloadQueue(shots, DownloadFormat.BOTH))
    }

    @Test fun datesSortNewestFirstAndUnknownStaysSeparate() {
        val shots = group(
            photo(5, "abc.jpg", "20260230T145310"),
            photo(6, "winter.jpg", "20251226T200000"),
            photo(4, "morning.jpg", "20261226T070000"),
            photo(7, "afternoon.jpg", "20261226T151200"),
            photo(12, "date.jpg", "20230101")
        )
        assertEquals(listOf(7L, 4L, 6L, 12L, 5L), shots.map { it.id })
        assertEquals(LocalDate.of(2023, 1, 1), shots[3].date)
        assertNull(shots.last().date)
        assertEquals(shots[0].date, shots[1].date)
    }

    @Test fun photosAtBothEndsOfDayStayTogetherUntilMidnight() {
        val shots = group(photo(1, "dawn.jpg", "20261224T000000"),
            photo(2, "night.jpg", "20261224T235959"), photo(3, "next.jpg", "20261225T000000"))
        assertEquals(listOf(listOf(3L), listOf(2L, 1L)),
            shots.groupBy { it.date }.values.map { day -> day.map { it.id } })
    }
}
