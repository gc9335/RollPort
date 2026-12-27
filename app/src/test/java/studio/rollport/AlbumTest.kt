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
