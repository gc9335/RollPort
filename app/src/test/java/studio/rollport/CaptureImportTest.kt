package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class CaptureImportTest {
    private fun pair(n: Int): Shot {
        val stem = "DSC_" + n.toString().padStart(4, '0')
        val jpg = Photo(n.toLong(), "$stem.JPG", 8, 24, 16, "20261231T203000", false, 1, 2)
        val raw = jpg.copy(id = 1000L + n, name = "$stem.NEF", size = 24, raw = true)
        return Shot(jpg.id, jpg, raw)
    }

    @Test fun allNefsIgnoresScreenProjectionAndSkipsOnlyVerifiedFiles() {
        val originals = (1..100).map(::pair)
        val rawOnly = Shot(2000, pair(1000).negative!!)
        val nrw = Shot(3000, pair(2000).negative!!.copy(name = "COOLPIX.NRW"))
        val source = originals + rawOnly + nrw + Shot(101, pair(101).cover)
        val selected = (1..10).mapTo(mutableSetOf()) { it + 1000L } + (1L..100L)
        val plan = planNef(5, "Z", "card", "folder", source, selected)
        assertEquals(101, plan.total)
        assertEquals(91, plan.count)
        assertEquals(91 * 24L, plan.bytes)
        assertEquals((1011L..1100L).toList() + 2000L, plan.batch!!.files.map { it.id })
        assertTrue(plan.batch.matches("Z", "card", source))
        assertFalse(plan.batch.matches("Z", "other", source))
        assertFalse(plan.batch.matches("Z2", "card", source))
        assertFalse(plan.batch.matches("Z", "card", originals))
        val stream = ByteArrayOutputStream()
        plan.batch.writeTo(stream)
        val read = ImportBatch.readFrom(ByteArrayInputStream(stream.toByteArray()))!!
        assertEquals(plan.batch.files, read.files)
        assertEquals(90, read.without(setOf(1011L))!!.files.size)
        assertNull(planNef(5, "Z", null, "folder", source,
            source.mapNotNull { it.negative?.id }.toSet()).batch)
    }

    @Test fun duplicateNotificationsNeverImportOldOrCompletedFiles() {
        val old = pair(1)
        val inbox = LiveInbox(setOf(1, 1001), LiveMode.BOTH)
        val shots = (1..4).map(::pair)
        assertNull(inbox.next("Z", null, shots))
        val handles = setOf(1, 1001, 2, 3, 4, 1002, 1003, 1004)
        inbox.observe(handles)
        val batch = inbox.next("Z", null, shots)!!
        assertEquals(listOf(2L, 3L, 4L, 1002L, 1003L, 1004L), batch.files.map { it.id })
        assertFalse(batch.files.contains(old.cover))
        inbox.submitted(batch)
        inbox.observe(handles.reversed().toSet())
        assertNull(inbox.next("Z", null, shots))
    }

    @Test fun rawFirstOrLateCompanionWillNotLoseTheOtherFormat() {
        for (rawFirst in listOf(false, true)) {
            val pair = pair(4)
            val first = if (rawFirst) pair.negative!! else pair.cover
            val last = if (rawFirst) pair.cover else pair.negative!!
            val inbox = LiveInbox(emptySet(), LiveMode.BOTH)
            inbox.observe(setOf(first.id.toInt()))
            val batch = inbox.next("Z", null, listOf(Shot(first.id, first)))!!
            assertEquals(listOf(first), batch.files)
            inbox.submitted(batch)
            inbox.observe(setOf(4, 1004))
            assertEquals(listOf(last), inbox.next("Z", null, listOf(pair.copy(id = first.id)))!!.files)
        }
    }

    @Test fun lateFileOfAnOldExposureIsExcluded() {
        val inbox = LiveInbox(setOf(4), LiveMode.BOTH)
        inbox.observe(setOf(4, 1004))
        assertNull(inbox.next("Z", null, listOf(pair(4))))
    }

    @Test fun jpegOnlyAndOffNeverImportRawEvenIfItAppearedFirst() {
        for (mode in listOf(LiveMode.JPG, LiveMode.OFF)) {
            val inbox = LiveInbox(emptySet(), mode)
            inbox.observe(setOf(1001))
            assertNull(inbox.next("Z", null, listOf(Shot(1001, pair(1).negative!!))))
            inbox.observe(setOf(1, 1001))
            val files = inbox.next("Z", null, listOf(pair(1)))?.files.orEmpty()
            assertEquals(if (mode == LiveMode.JPG) listOf(pair(1).cover) else emptyList(), files)
        }
    }

    @Test(expected = IOException::class)
    fun aMissingHandleStopsAutomaticWrites() {
        LiveInbox(setOf(1, 2, 3), LiveMode.BOTH).observe(setOf(1, 3, 4))
    }

    @Test fun idlePollingDoesNotRevisitTheAlbumForIgnoredFiles() {
        val inbox = LiveInbox(emptySet(), LiveMode.JPG)
        inbox.observe(setOf(1001, 2, 3, 4))
        inbox.resolved(mapOf(1001 to pair(1).negative, 2 to null, 3 to null, 4 to pair(4).cover))
        val batch = inbox.next("Z", null, listOf(pair(4)))!!
        assertEquals(listOf(pair(4).cover), batch.files)
        inbox.submitted(batch)
        assertFalse(inbox.hasPending)
        inbox.observe(setOf(1001, 4, 3, 2))
        assertFalse(inbox.hasPending)
        inbox.observe(setOf(1001, 4, 3, 2, 1))
        assertEquals(listOf(pair(1).cover), inbox.next("Z", null, listOf(pair(1)))!!.files)
    }

    @Test fun delayedJpegGoesAheadOfRawAndDoesNotBlockOtherJpegs() {
        val inbox = LiveInbox(emptySet(), LiveMode.BOTH)
        inbox.observe(setOf(1001, 2), now = 100)
        val rawOnly = Shot(1001, pair(1).negative!!)
        val first = inbox.next("Z", null, listOf(rawOnly, pair(2)), now = 250)!!
        assertEquals(listOf(pair(2).cover), first.files)
        inbox.submitted(first)
        assertTrue(inbox.hasPending)
        assertNull(inbox.next("Z", null, listOf(rawOnly), now = 1150))
        inbox.observe(setOf(1001, 2, 1), now = 1200)
        val next = inbox.next("Z", null, listOf(pair(1).copy(id = 1001)), now = 1200)!!
        assertEquals(listOf(pair(1).cover, pair(1).negative), next.files)
        inbox.submitted(next)
        assertFalse(inbox.hasPending)
    }

    @Test fun loneRawIsReleasedWithoutAnyFurtherCameraEvents() {
        val inbox = LiveInbox(emptySet(), LiveMode.BOTH)
        val raw = pair(4).negative!!
        val shots = listOf(Shot(raw.id, raw))
        inbox.observe(setOf(1004), now = 500)
        assertNull(inbox.next("Z", null, shots, now = 500))
        inbox.observe(setOf(1004), now = 900)
        assertEquals(listOf(raw), inbox.next("Z", null, shots, now = 1700)!!.files)
    }

    @Test fun alternatingNikonRangesDoNotSplitASameSecondBurstOrChangeItsIds() {
        val index = ShotIndex()
        for (n in 9 downTo 7) {
            val id = (if (n % 2 == 0) 0x29000000L else 0x09000000L) + n
            val stem = "Z_00000$n"
            val raw = pair(n).negative!!.copy(id = id, name = "$stem.NEF", taken = "")
            val jpg = pair(n).cover.copy(id = id xor 0x20000000L, name = "$stem.JPG")
            index.add(raw)
            val before = index.snapshot()
            index.add(jpg)
            assertTrue(before.any { it.id == id && it.cover == raw })
        }
        val shots = index.snapshot()
        assertEquals(listOf(0x09000009L, 0x29000008L, 0x09000007L), shots.map { it.id })
        assertEquals(shots, burstGroups(shots)[shots.first().id])
        assertEquals(3, planNef(1, "Z", null, "folder", shots, emptySet()).count)
    }

    @Test fun twoFilesWithSameNikonPositionAndTimeStayDistinctIfTheyAreNotAPair() {
        val index = ShotIndex()
        index.add(pair(6).cover.copy(id = 0x09000006L))
        index.add(pair(6).cover.copy(id = 0x29000006L, storageId = 2))
        assertEquals(2, index.snapshot().size)
    }

    @Test fun searchNeverHidesMembersOfAnIncompleteBurst() {
        val shots = (1..8).map(::pair)
        val groups = mapOf(1L to shots.take(4), 5L to shots.drop(4))
        assertSame(groups, visibleBurstGroups(shots, shots, groups))
        val subset = shots.filterNot { it.id == 3L }
        val result = visibleBurstGroups(shots, subset, groups)
        assertEquals(setOf(5L), result.keys)
        assertEquals(listOf(1L, 2L, 4L, 5L), BurstView(subset, result, emptySet()).tiles.map { it.id })
        assertTrue(visibleBurstGroups(shots, shots.dropLast(6), groups).isEmpty())
        assertTrue(visibleBurstGroups(shots, shots.reversed(), groups).isEmpty())
    }

    @Test fun foldedTilesAreNeverTheDownloadList() {
        val shots = (1..12).map(::pair)
        val groups = burstGroups(shots)
        val closed = BurstView(shots, groups, emptySet())
        assertEquals(1, closed.tiles.size)
        assertEquals(12, closed.countIn(closed.tiles))
        assertEquals(1L, closed.tileId(12))
        val all = shots.mapTo(linkedSetOf()) { it.id }
        assertEquals(all, closed.realSelection(setOf(1L)))
        assertEquals(setOf(1L), closed.tileSelection(all))
        val open = BurstView(shots, groups, setOf(1L))
        assertEquals(shots, open.tiles)
        assertEquals(setOf(2L, 9L), open.realSelection(setOf(2L, 9L)))
        assertEquals(9L, open.tileId(9))
        assertEquals(12, planNef(1, "Z", null, "album", shots, emptySet()).count)
        val both = downloadQueue(shots, DownloadFormat.BOTH)
        assertEquals(shots.map { it.cover } + shots.map { it.negative!! }, both)
    }
}
