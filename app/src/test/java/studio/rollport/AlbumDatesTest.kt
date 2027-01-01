package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.random.Random

class AlbumDatesTest {
    private val newest = LocalDate.of(2026, 1, 2)
    private fun shot(id: Long, day: LocalDate?) = Shot(id, Photo(id, "P$id.JPG", 14, 3, 2,
        day?.format(DateTimeFormatter.BASIC_ISO_DATE).orEmpty(), false))

    @Test fun captureDatesMatchTheStrictPtpFormatWithOptionalSuffixes() {
        val fmt = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT)
        val random = Random(420)
        for (year in listOf(0, 1, 1899, 1900, 1999, 2000, 2024, 2026, 2100, 9999)) {
            for (month in 1..12) {
                val date = YearMonth.of(year, month).atEndOfMonth()
                for (time in listOf(date.atStartOfDay(), date.atTime(23, 59, 59),
                    date.atTime(random.nextInt(24), random.nextInt(60), random.nextInt(60)))) {
                    val text = time.format(fmt)
                    assertEquals(time, captureTime(text))
                    assertEquals(time, captureTime(text + ".25+0800"))
                    assertEquals(time, captureTime(text + "Z"))
                }
            }
        }
        for (text in listOf("", "20261231", "20261231T23595", "20260229T120000", "19000229T100000",
            "20260431T000000", "20261301T235959", "20260001T235959", "20260100T010000",
            "20260201t120000", "20261231T240000", "20260101T126000", "20260101T235960")) {
            val expected = runCatching { LocalDateTime.parse(text.take(15), fmt) }.getOrNull()
            assertEquals(text, expected, captureTime(text))
        }
        val valid = "20241231T235959"
        for (i in valid.indices) assertNull(captureTime(valid.replaceRange(i, i + 1, "x")))
        assertEquals(LocalDate.of(2024, 2, 29), shot(3, LocalDate.of(2024, 2, 29)).date)
    }

    @Test fun datesAndIndicesMatchSequentialGroupingIncludingMissingDays() {
        val random = Random(501)
        for (size in listOf(0, 1, 2, 3, 7, 16, 31, 64, 513, 4097)) {
            val shots = (1..size).map { i ->
                val day = if (i % 13 == 0) null else newest.minusDays(random.nextLong(130))
                shot(i.toLong(), day)
            }.sortedByDescending { it.date }
            val expected = shots.groupBy { it.date }
            for (headings in listOf(false, true)) {
                val days = photoDays(shots, headings)
                assertEquals(expected.keys.toList(), days.map { it.date })
                var index = 0
                days.forEachIndexed { n, d ->
                    assertEquals(index, d.index)
                    assertEquals(expected[d.date], d.shots)
                    assertEquals(n, days.dayAt(index))
                    index += d.shots.size + if (headings) 1 else 0
                    assertEquals(n, days.dayAt(index - 1))
                }
            }
            val months = shots.groupBy { it.date?.let(YearMonth::from) }
            assertEquals(months.map { PhotoMonth(it.key, it.value) }, photoMonths(shots))
            for (offset in -1L..131L) {
                val target = newest.minusDays(offset)
                assertEquals(expected[target].orEmpty(), shotsOnDate(shots, target))
            }
        }
    }

    @Test fun largeGroupNavigationUsesBoundedLookupsAndKeepsPhotoReferences() {
        val first = shot(1, newest)
        val second = shot(2, newest.minusMonths(1))
        var reads = 0
        val rows = object : AbstractList<Shot>(), RandomAccess {
            override val size = 100_000
            override fun get(index: Int): Shot {
                reads++
                return if (index < 90001) first else second
            }
        }
        assertEquals(listOf(90001, 9999), photoDays(rows, true).map { it.shots.size })
        assertEquals(listOf(90001, 9999), photoMonths(rows).map { it.photos.size })
        val match = shotsOnDate(rows, newest.minusMonths(1))
        assertEquals(9999, match.size)
        assertSame(second, match.first())
        assertTrue("expected logarithmic lookups, saw $reads", reads < 140)
    }
}
