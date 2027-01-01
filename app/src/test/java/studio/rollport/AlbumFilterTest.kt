package studio.rollport

import org.junit.Assert.*
import org.junit.Test

class AlbumFilterTest {
    private fun photo(id: Long, name: String, taken: String = "20261225T143000") =
        Photo(id, name, 12_000_000L, 5568, 3712, taken, name.endsWith(".NEF", ignoreCase = true))

    private val jpeg = Shot(101L, photo(1L, "Beach.JPG"))
    private val pair = Shot(102L, photo(2L, "Preview.JPG"), photo(3L, "DSC_0042.NEF"))
    private val raw = Shot(103L, photo(4L, "Forest.NEF", "20260305T091500"))
    private val shots = listOf(raw, pair, jpeg)

    @Test fun blankFilterReturnsOriginalList() {
        for (text in listOf("", "   ", "\t\n", "　")) {
            val filter = AlbumFilter(text)
            assertFalse(filter.active)
            assertSame(shots, filter.apply(shots, setOf(1L)))
        }
        assertTrue(AlbumFilter("jpg").active)
        assertTrue(AlbumFilter(status = SaveFilter.SAVED).active)
        assertTrue(AlbumFilter(format = FileFilter.PAIR).active)
        assertTrue(AlbumFilter("jpg").apply(emptyList(), emptySet()).isEmpty())
    }

    @Test fun formatsAreMutuallyExclusive() {
        fun select(format: FileFilter) = AlbumFilter(format = format).apply(shots, emptySet())
        assertEquals(shots, select(FileFilter.ANY))
        assertEquals(listOf(jpeg), select(FileFilter.JPEG))
        assertEquals(listOf(pair), select(FileFilter.PAIR))
        assertEquals(listOf(raw), select(FileFilter.RAW))
    }

    @Test fun stableShotIdsDoNotCountAsSavedFiles() {
        val saved = shots.map { it.id }.toSet()
        assertEquals(shots, AlbumFilter(status = SaveFilter.UNSAVED).apply(shots, saved))
        assertTrue(AlbumFilter(status = SaveFilter.SAVED).apply(shots, saved).isEmpty())
        assertTrue(AlbumFilter(status = SaveFilter.PARTIAL).apply(shots, saved).isEmpty())
    }

    @Test fun eitherFileAloneMakesAPairPartial() {
        for (saved in listOf(setOf(2L), setOf(3L))) {
            assertEquals(listOf(pair), AlbumFilter(status = SaveFilter.PARTIAL).apply(shots, saved))
            assertEquals(listOf(raw, jpeg), AlbumFilter(status = SaveFilter.UNSAVED).apply(shots, saved))
            assertTrue(AlbumFilter(status = SaveFilter.SAVED).apply(shots, saved).isEmpty())
        }
    }

    @Test fun singlesNeedOnlyTheirCoverAndPairsNeedBothFiles() {
        val singles = setOf(1L, 4L)
        val complete = singles + setOf(2L, 3L)
        val saved = AlbumFilter(status = SaveFilter.SAVED)
        val partial = AlbumFilter(status = SaveFilter.PARTIAL)
        assertEquals(listOf(raw, jpeg), saved.apply(shots, singles))
        assertEquals(shots, saved.apply(shots, complete))
        assertTrue(partial.apply(shots, singles).isEmpty())
        assertTrue(partial.apply(shots, complete).isEmpty())
        assertTrue(AlbumFilter(status = SaveFilter.UNSAVED).apply(shots, complete).isEmpty())
    }

    @Test fun rawDiscoveredFirstDoesNotHideMissingJpeg() {
        val rawFirst = pair.copy(id = 3L)
        val input = listOf(rawFirst)
        assertEquals(input, AlbumFilter(status = SaveFilter.PARTIAL).apply(input, setOf(3L)))
        assertTrue(AlbumFilter(status = SaveFilter.SAVED).apply(input, setOf(3L)).isEmpty())
        assertEquals(input, AlbumFilter(status = SaveFilter.SAVED).apply(input, setOf(2L, 3L)))
    }

    @Test fun searchesBothNamesIgnoringCaseAndPreservesOrder() {
        assertEquals(listOf(pair, jpeg), AlbumFilter(".jPg").apply(shots, emptySet()))
        assertEquals(listOf(raw, pair), AlbumFilter("nef").apply(shots, emptySet()))
        assertEquals(listOf(pair), AlbumFilter("  PREview\t0042  ").apply(shots, emptySet()))
        assertTrue(AlbumFilter("beach forest").apply(shots, emptySet()).isEmpty())
    }

    @Test fun recognizesCompactSeparatedAndChineseDates() {
        for (query in listOf("202612", "20261225", "2026-12-25", "2026/12/25", "2026年12月25日")) {
            assertEquals(query, listOf(pair, jpeg), AlbumFilter(query).apply(shots, emptySet()))
        }
        for (query in listOf("202603", "2026-3", "2026/3/5", "2026-03-5", "2026年3月5日", "2026年03月05日")) {
            assertEquals(query, listOf(raw), AlbumFilter(query).apply(shots, emptySet()))
        }
        assertEquals(shots, AlbumFilter("2026").apply(shots, emptySet()))
        for (query in listOf("2026-1", "2026-12-2", "2026/13/25", "2026年3月0日")) {
            assertTrue(query, AlbumFilter(query).apply(shots, emptySet()).isEmpty())
        }
    }

    @Test fun usesShotDateIncludingDateOnlyAndCompanionFallback() {
        val dateOnly = Shot(5L, photo(5L, "Day.JPG", "20261225"))
        val fallback = Shot(6L, photo(6L, "Unknown.JPG", ""), photo(7L, "Mate.NEF"))
        val missing = Shot(8L, photo(8L, "Lost.JPG", "invalid"))
        val input = listOf(missing, dateOnly, fallback)
        assertEquals(listOf(dateOnly, fallback), AlbumFilter("20261225").apply(input, emptySet()))
        assertEquals(listOf(missing), AlbumFilter("lost").apply(input, emptySet()))
    }

    @Test fun dateLikeTermsStillMatchFilenames() {
        val named = Shot(9L, photo(9L, "IMG_202612.JPG", ""))
        assertEquals(listOf(named), AlbumFilter("202612").apply(listOf(named), emptySet()))
    }

    @Test fun textStatusAndFormatAreCombinedWithAnd() {
        val filter = AlbumFilter("preVIEW　nef 2026/12/25", SaveFilter.PARTIAL, FileFilter.PAIR)
        assertEquals(listOf(pair), filter.apply(shots, setOf(3L)))
        assertTrue(filter.apply(shots, setOf(2L, 3L)).isEmpty())
        assertTrue(filter.copy(format = FileFilter.JPEG).apply(shots, setOf(3L)).isEmpty())
        assertTrue(filter.copy(text = "preview 202603").apply(shots, setOf(3L)).isEmpty())
    }

    @Test fun remainingTimeUsesDecimalMegabytesAndRoundsUp() {
        assertEquals(1L, remainingSeconds(1L, 1_000_001L, 1.0))
        assertEquals(2L, remainingSeconds(1L, 1_000_002L, 1.0))
        assertEquals(3L, remainingSeconds(500_000L, 5_500_001L, 2.5))
        assertEquals(4L, remainingSeconds(1_000_000L, 3_000_000L, 0.5))
        assertEquals(1L, remainingSeconds(Long.MAX_VALUE - 1L, Long.MAX_VALUE, 12.0))
    }

    @Test fun remainingTimeRejectsInvalidOrFinishedProgress() {
        for (speed in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertNull(remainingSeconds(1L, 10L, speed))
        }
        assertNull(remainingSeconds(0L, 10L, 1.0))
        assertNull(remainingSeconds(-1L, 10L, 1.0))
        assertNull(remainingSeconds(1L, 0L, 1.0))
        assertNull(remainingSeconds(1L, -1L, 1.0))
        assertNull(remainingSeconds(10L, 10L, 1.0))
        assertNull(remainingSeconds(11L, 10L, 1.0))
        assertNull(remainingSeconds(1L, Long.MAX_VALUE, Double.MIN_VALUE))
    }
}
