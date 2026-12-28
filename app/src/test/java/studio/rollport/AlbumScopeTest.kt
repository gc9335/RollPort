package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import studio.rollport.ui.AlbumNavigation
import studio.rollport.ui.Period
import java.time.LocalDate
import java.time.YearMonth

class AlbumScopeTest {
    private val date = LocalDate.of(2022, 11, 21)
    private val shots = listOf(Shot(1, Photo(1, "one.JPG", 800, 800, 600, "20221121T140000", false)))

    @Test fun switchingTabsDoesNotForwardDatesOrPendingJumps() {
        val album = AlbumNavigation()
        val days = album.grid
        album.markFocusedDate(date)
        album.jump = date
        album.open(Period.ALL, shots)
        assertNull(album.jump)
        val all = album.grid
        assertNotSame(days, all)
        album.open(Period.MONTH, shots)
        assertTrue(album.inMonthOverview)
        assertNull(album.jump)
        album.open(Period.DAY, shots)
        assertSame(days, album.grid)
        assertNull(album.jump)
        album.open(Period.ALL, shots)
        assertSame(all, album.grid)
        assertNull(album.jump)
    }

    @Test fun repeatedDayTapKeepsFocusAndBackRestoresOriginalGrid() {
        val album = AlbumNavigation()
        val original = album.grid
        album.focus(date)
        val day = album.grid
        assertNotSame(original, day)
        repeat(2) { album.open(Period.DAY, shots) }
        assertEquals(date, album.focusedDay)
        assertSame(day, album.grid)
        album.leaveDay()
        assertSame(original, album.grid)
        assertNull(album.jump)
    }

    @Test fun overviewAndMonthsOwnSeparateLists() {
        val album = AlbumNavigation()
        album.open(Period.MONTH, shots)
        val overview = album.grid
        val nov = YearMonth.from(date)
        album.openMonthDetail(nov)
        val detail = album.grid
        album.open(Period.MONTH, shots)
        assertSame(detail, album.grid)
        album.chooseMonth(nov.minusMonths(1))
        assertNotSame(detail, album.grid)
        album.chooseMonth(nov)
        assertSame(detail, album.grid)
        album.open(Period.ALL, shots)
        album.open(Period.MONTH, shots)
        assertSame(overview, album.grid)
        album.openMonthDetail(nov)
        assertSame(detail, album.grid)
    }
}
