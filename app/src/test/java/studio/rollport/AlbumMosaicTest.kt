package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import studio.rollport.ui.buildMosaicCells
import studio.rollport.ui.collapsedMosaicWeights
import studio.rollport.ui.mosaicSpanCols

class AlbumMosaicTest {
    private val shots = List(1277) { index ->
        val id = 1277L - index
        Shot(id, Photo(id, "DSC_$id.JPG", 12_345, 5568, 3712, "", false))
    }

    @Test fun changingDensityNeverReordersOrDropsAnyCapture() {
        for (size in (0..47) + listOf(111, 380, 1277)) {
            val source = shots.take(size)
            for (cols in 2..8) {
                val width = mosaicSpanCols(cols)
                val cells = buildMosaicCells(source, cols)
                assertEquals(size, cells.size)
                var used = 0
                var rowHeight = 0f
                cells.forEachIndexed { index, cell ->
                    assertSame(source[index], cell.shot)
                    assertTrue(cell.span in 1..width)
                    assertTrue(cell.heightFactor.isFinite() && cell.heightFactor > 0)
                    if (used == 0) rowHeight = cell.heightFactor
                    assertEquals(rowHeight, cell.heightFactor, 0f)
                    used += cell.span
                    assertTrue("row overflow for $size at $cols", used <= width)
                    if (used == width) used = 0
                }
                assertEquals("unfilled row for $size at $cols", 0, used)
            }
        }
    }

    @Test fun collapsedDayHasOneWeightPerVisiblePhotoAndNoNegativeWidths() {
        for (slots in listOf(4, 5)) for (count in listOf(0, 1, 2, 3, 4, 5, 11, 1277)) {
            val visible = minOf(count, slots)
            val (weights, blank) = collapsedMosaicWeights(visible, slots)
            assertEquals(visible, weights.size)
            assertTrue(weights.all { it.isFinite() && it > 0f })
            assertTrue(blank.isFinite() && blank >= 0f)
            if (visible >= 2) assertTrue(weights.distinct().size > 1)
            if (visible == slots) assertEquals(0f, blank, 0f)
        }
    }
}
