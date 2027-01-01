package studio.rollport

import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class GridAnchorTest {
    private fun shot(n: Int) = Shot(n.toLong(), Photo(n.toLong(), "S$n.JPG", 7, 8, 5, "", false))

    @Test fun matchesLayoutAcrossHeadingsShortRowsAndStaleIndices() {
        val random = Random(420)
        repeat(250) {
            val cols = random.nextInt(2, 13)
            val header = random.nextInt(30, 92)
            val tile = random.nextInt(42, 401)
            val gap = random.nextInt(0, 19)
            var id = 0
            val days = List(random.nextInt(1, 36)) { day ->
                val first = id + day
                PhotoDay(LocalDate.of(2026, 12, 21).minusDays(day.toLong()),
                    List(random.nextInt(1, 45)) { shot(id++) }, first)
            }
            // Reference layout builds every row, independent of the backwards lookup.
            val rows = buildList {
                var y = 0
                for (d in days) {
                    add(d.index to y)
                    y += header + gap
                    for (i in d.shots.indices step cols) {
                        add(d.index + 1 + i to y)
                        y += tile + gap
                    }
                }
            }
            repeat(12) {
                val d = days.random(random)
                val p = random.nextInt(d.shots.size)
                val index = d.index + 1 + p
                val line = rows.last { it.first <= index }
                val y = random.nextInt(0, 2200).toFloat()
                val relative = random.nextInt(9) / 8f
                val expectedY = (line.second + tile * relative - y).roundToInt().coerceAtLeast(0)
                val top = rows.last { it.second <= expectedY }
                val expected = top.first to (expectedY - top.second)
                for (hint in listOf(index, index - 1, index + 1, null)) {
                    assertEquals(expected, regularGridAnchor(days, true, cols, d.shots[p].id,
                        hint, y, relative, tile, gap, header))
                }
            }
        }
    }

    @Test fun flatGridIgnoresDateBreaksAndMissingTargets() {
        val days = listOf(PhotoDay(null, listOf(shot(1), shot(2)), 0),
            PhotoDay(null, List(5) { shot(it + 3) }, 2))
        for (hint in listOf(6, 0, 50, null)) {
            assertEquals(3 to 29, regularGridAnchor(days, false, 3, 7, hint, 125f, 0.5f, 100, 4, 40))
            assertNull(regularGridAnchor(days, false, 3, 18, hint, 125f, 0.5f, 100, 4, 40))
        }
        assertNull(regularGridAnchor(emptyList(), true, 4, 1, 0, 0f, 0f, 75, 2, 30))
    }

    @Test fun usesOnlyTheTouchedPhotoOnLongShoot() {
        var accesses = 0
        val shots = object : AbstractList<Shot>() {
            override val size = 100_000
            override fun get(index: Int): Shot {
                accesses++
                return shot(index)
            }
        }
        val days = listOf(PhotoDay(null, shots, 0))
        assertNotNull(regularGridAnchor(days, true, 4, 99_998, 99_999, 950f, 0.6f, 130, 3, 60))
        assertEquals(1, accesses)
    }
}
