package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import studio.rollport.ui.AlbumLayout
import studio.rollport.ui.AlbumNavigation
import studio.rollport.ui.Period
import java.time.LocalDate
import java.time.YearMonth

class AlbumNavigationTest {
    @Test fun fractionalDensityAndAnchorSurviveUntilAnotherGesture() {
        val album = AlbumNavigation()
        for (target in listOf(3.04f, 3.24f, 4.35f, 5.935f, 7.85f, 3.12f)) {
            val start = album.density
            album.commitDensity(target, 70L, 320f, 0.23f, true)
            assertEquals(target, album.density, 0.0001f)
            val anchor = requireNotNull(album.zoomAnchor)
            assertEquals(70L, anchor.id)
            assertEquals(320f, anchor.targetY, 0.0001f)
            assertEquals(0.23f, anchor.relativeY, 0.0001f)
            assertEquals(start, anchor.fromDensity, 0.0001f)
            assertEquals(album.layout, anchor.fromLayout)
        }
        album.commitDensity(1f, null, 0f, 0f, true)
        assertEquals(2f, album.density, 0f)
        album.commitDensity(11f, null, 0f, 0f, true)
        assertEquals(8f, album.density, 0f)
        album.commitDensity(7.91f, null, 0f, 0f, true)
        assertEquals(7.91f, album.density, 0.001f)
    }

    @Test fun monthTabStartsWithCoversAndKeepsOverviewWhenGoingBack() {
        val album = AlbumNavigation()
        album.open(Period.MONTH, emptyList())
        val covers = album.grid
        assertTrue(album.inMonthOverview)
        val dec = YearMonth.of(2026, 12)
        album.openMonthDetail(dec)
        assertFalse(album.inMonthOverview)
        assertNotSame(covers, album.grid)
        assertEquals(dec, album.month)
        album.leaveMonthDetail()
        assertTrue(album.inMonthOverview)
        assertSame(covers, album.grid)
        album.openMonthDetail(dec)
        album.open(Period.ALL, emptyList())
        album.open(Period.MONTH, emptyList())
        assertTrue(album.inMonthOverview)
        assertSame(covers, album.grid)
    }

    @Test fun calendarFocusDoesNotChangeSourceMonthOrGrid() {
        val album = AlbumNavigation()
        album.open(Period.MONTH, emptyList())
        album.setLayoutMode(AlbumLayout.MOSAIC)
        val month = YearMonth.of(2026, 11)
        album.openMonthDetail(month)
        val source = album.grid
        val day = LocalDate.of(2026, 10, 18)
        album.focus(day)
        assertEquals(day, album.focusedDay)
        assertNotSame(source, album.grid)
        album.leaveDay()
        assertNull(album.focusedDay)
        assertEquals(Period.MONTH, album.period)
        assertEquals(month, album.month)
        assertSame(source, album.grid)
        assertEquals(AlbumLayout.MOSAIC, album.layout)
    }
}
