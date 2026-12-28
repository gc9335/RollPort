package studio.rollport

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class PreviewPlanTest {
    private fun shot(id: Int, date: String = "20261220"): Shot {
        val jpeg = makePhoto(id, "IMG_$id.JPG", 123L, 100, 80, date + "T192855")!!
        return Shot(jpeg.id, jpeg, jpeg.copy(id = id + 10000L, raw = true, name = "IMG_$id.NEF"))
    }

    private fun tile(level: Int) = ByteArray(192) { level.toByte() }

    @Test fun onlySmallCompleteJpegPreviewsBypassRecompression() {
        val source = shot(7).cover.copy(size = 8L shl 20)
        val jpeg = byteArrayOf(-1, -40, 12, 23, -1, -39)
        assertTrue(jpeg.isCompactPreviewOf(source))
        assertFalse(jpeg.isCompactPreviewOf(source.copy(size = jpeg.size.toLong())))
        assertFalse(byteArrayOf().isCompactPreviewOf(source))
        assertFalse(jpeg.copyOf(5).isCompactPreviewOf(source))
        assertFalse((jpeg + ByteArray(33000) + jpeg).isCompactPreviewOf(source))
    }

    @Test fun samplesOnePerDayThenDispersedShotsAndCoversEveryRemainingPhotoOnce() {
        val shots = (1..15).map { shot(it, if (it <= 9) "20261220" else "20261219") } +
            shot(16, "unknown")
        val plan = PreviewPlan(shots)
        val order = mutableListOf<Long>()
        while (true) {
            val next = plan.next(null) ?: break
            assertFalse(next.cover.raw)
            order.add(next.id)
            plan.offer(next, tile((order.last() * 50L % 256L).toInt()))
        }
        assertEquals(listOf(1L,10L,5L,13L,9L,15L), order.take(6))
        assertEquals(shots.map { it.id }, order.sorted())
        assertEquals(2, plan.covers.size)
        assertTrue(plan.covers.all { it.value.size <= 3 })
    }

    @Test fun nearDuplicatesNeverBecomeFillerAndNoPhotoIsDeleted() {
        val shots = (1..12).map { shot(it) }
        val plan = PreviewPlan(shots)
        var count = 0
        while (true) {
            val candidate = plan.next(null) ?: break
            count++
            val pattern = when (candidate.id) {
                4L -> tile(165)
                8L -> tile(246)
                else -> tile(42 + count)
            }
            plan.offer(candidate, pattern)
        }
        assertEquals(12, count)
        assertEquals(listOf(1L,4L,8L), plan.covers.values.single().map { it.id })
        val one = PreviewPlan(shots)
        repeat(shots.size) { one.offer(one.next(null)!!, tile(83)) }
        assertEquals(1, one.covers.values.single().size)
    }

    @Test fun newMonthCanPreemptAndThenResumeRemainingDays() {
        val shots = listOf(shot(2), shot(3), shot(4, "20261010"), shot(5, "20261010"), shot(6,"20260502"))
        val plan = PreviewPlan(shots)
        assertEquals(2L, plan.next(null)!!.id)
        val october = YearMonth.of(2026,10)
        assertEquals(4L, plan.next(october)!!.id)
        assertEquals(5L, plan.next(october)!!.id)
        assertEquals(6L, plan.next(null)!!.id)
        assertEquals(3L, plan.next(null)!!.id)
        assertNull(plan.next(october))
    }

    @Test fun everyDayGetsThreeEarlyChancesEvenWhenTheVisibleMonthKeepsChanging() {
        val dates = listOf("20260202", "20260131", "20260201", "20260130")
        val plan = PreviewPlan(dates.flatMapIndexed { i, date ->
            (1..5).map { shot(i * 10 + it, date) }
        })
        val order = (0 until 20).map { turn ->
            val candidate = plan.next(YearMonth.of(2026, if (turn % 2 == 0) 1 else 2))!!
            if (turn % 3 != 0) plan.offer(candidate, tile(128))
            candidate.id.toInt()
        }
        assertEquals(listOf(11,1,31,21,13,3,33,23,15,5,35,25), order.take(12))
        assertEquals(20, order.distinct().size)
        assertTrue(plan.covers.values.all { it.size == 1 })
        assertNull(plan.next(null))
    }

    @Test fun missAndUnknownDateDoNotBlockIdleFill() {
        val plan = PreviewPlan(listOf(shot(1),shot(2),shot(3,"unknown")))
        assertEquals(1L, plan.next(null)!!.id)
        val next = plan.next(null)!!
        assertTrue(plan.offer(next, tile(42)))
        assertEquals(3L,plan.next(null)!!.id)
        assertFalse(plan.lookingForCover)
        assertNull(plan.next(null))
        assertNull(PreviewPlan(emptyList()).next(null))
    }

    @Test fun fingerprintKeepsSceneAndColourChangesButIgnoresSmallExposureDifferences() {
        val a = ByteArray(192) { if (it < 96) 12 else 105 }
        val b = ByteArray(192) { if (it < 96) 27 else 114 }
        assertTrue(similarCover(a,b))
        assertTrue(similarCover(b,a))
        assertFalse(similarCover(a, a.reversedArray()))
        assertFalse(similarCover(a, ByteArray(192) { if (it % 3 == 2) 121 else 45 }))
        assertFalse(similarCover(byteArrayOf(), byteArrayOf()))
    }

    @Test fun budgetIs64BitAndKeepsSpaceForOriginals() {
        assertEquals(2147483648L, PREVIEW_LIMIT)
        val free = 3L shl 30
        assertTrue(canPrefetch(0,free))
        assertTrue(canPrefetch(PREVIEW_LIMIT - MAX_PREVIEW,free))
        assertFalse(canPrefetch(PREVIEW_LIMIT - MAX_PREVIEW + 1,free))
        assertFalse(canPrefetch(PREVIEW_LIMIT,free))
        assertFalse(canPrefetch(0,STORAGE_RESERVE))
        assertFalse(canPrefetch(0,0))
    }

    @Test fun reversingDragRestoresInitialSelectionAndCanDeselect() {
        val ids = listOf(15L,2L,10L,26L,31L,35L)
        val add = PhotoRange(ids, 2, setOf(31L))
        assertEquals(setOf(2L,10L,26L,31L,35L), add.through(35))
        assertEquals(setOf(2L,10L,31L), add.through(10))
        assertEquals(setOf(15L,2L,31L), add.through(15))
        val remove = PhotoRange(ids, 26, setOf(2L,10L,26L,35L))
        assertEquals(setOf(35L), remove.through(15))
        assertEquals(setOf(2L,10L), remove.through(35))
        assertEquals(setOf(2L,10L,35L), remove.through(26))
        assertEquals(setOf(2L,10L,26L,35L), remove.through(404))
    }
}
