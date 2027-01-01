package studio.rollport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class BurstGroupsTest {
    private fun shot(
        number: Int,
        second: Int = 0,
        prefix: String = "DSC_",
        storage: Int = 1,
        parent: Int = 10,
        taken: String = "20261231T1200${second.toString().padStart(2, '0')}",
        name: String = prefix + number.toString().padStart(4, '0') + ".JPG",
        id: Long = number.toLong(),
        raw: Boolean = false
    ): Shot {
        val photo = Photo(
            id = id,
            name = name,
            size = 1024L,
            width = 6000,
            height = 4000,
            taken = taken,
            raw = raw,
            storageId = storage,
            parentId = parent
        )
        return Shot(id, photo)
    }

    private fun sta(number: Int, second: Int = 0): Shot {
        val stem = number.toString(16).uppercase(Locale.ROOT).padStart(6, '0')
        val photo = Photo(
            id = 0x09000000L + number,
            name = "Z_$stem.JPG",
            size = 1024L,
            width = 0,
            height = 0,
            taken = "20261231T1200${second.toString().padStart(2, '0')}",
            raw = false,
            storageId = 1,
            parentId = 0
        )
        return Shot(photo.id, photo)
    }

    private fun assertSingleGroup(shots: List<Shot>) {
        val groups = burstGroups(shots)
        assertEquals(listOf(shots.first().id), groups.keys.toList())
        val members = groups.getValue(shots.first().id)
        assertEquals(shots.size, members.size)
        shots.forEachIndexed { index, shot ->
            assertSame(shot, members[index])
        }
    }

    @Test
    fun emptyAndShortInputsNeverGroup() {
        assertTrue(burstGroups(emptyList()).isEmpty())
        assertTrue(burstGroups(listOf(shot(1))).isEmpty())
        assertTrue(burstGroups(listOf(shot(1), shot(2))).isEmpty())
    }

    @Test
    fun threeShotsInOneSecondFormGroup() {
        assertSingleGroup(listOf(shot(1), shot(2), shot(3)))
    }

    @Test
    fun descendingNumbersPreserveInputOrder() {
        assertSingleGroup(listOf(shot(102), shot(101), shot(100)))
    }

    @Test
    fun ascendingCaptureTimesAreSupported() {
        assertSingleGroup(
            listOf(
                shot(10, 0),
                shot(11, 0),
                shot(12, 1),
                shot(13, 1),
                shot(14, 2)
            )
        )
    }

    @Test
    fun descendingCaptureTimesAreSupported() {
        assertSingleGroup(
            listOf(
                shot(14, 2),
                shot(13, 1),
                shot(12, 1),
                shot(11, 0),
                shot(10, 0)
            )
        )
    }

    @Test
    fun differentNumberDirectionsWithinSecondsPreserveOrder() {
        assertSingleGroup(
            listOf(
                shot(2, 0),
                shot(1, 0),
                shot(3, 1),
                shot(4, 1),
                shot(6, 2),
                shot(5, 2)
            )
        )
    }

    @Test
    fun reverseTimeWithAscendingNumbersInsideEachSecond() {
        assertSingleGroup(
            listOf(
                shot(5, 2),
                shot(6, 2),
                shot(3, 1),
                shot(4, 1),
                shot(1, 0),
                shot(2, 0)
            )
        )
    }

    @Test
    fun minimumDensityAcrossSecondBoundary() {
        assertSingleGroup(listOf(shot(1, 0), shot(2, 0), shot(3, 1)))
        assertSingleGroup(listOf(shot(1, 0), shot(2, 1), shot(3, 1)))
    }

    @Test
    fun ordinaryOnePerSecondDoesNotGroup() {
        val shots = (1..30).map { shot(it, it) }
        assertTrue(burstGroups(shots).isEmpty())
        assertTrue(burstGroups(shots.reversed()).isEmpty())
    }

    @Test
    fun sparseTailDoesNotExtendDenseBurstIndefinitely() {
        val shots = listOf(shot(1), shot(2), shot(3)) +
            (4..30).map { shot(it, it - 3) }

        val groups = burstGroups(shots)
        assertEquals(listOf(1L), groups.keys.toList())
        assertEquals(listOf(1L, 2L, 3L, 4L), groups.getValue(1L).map { it.id })
    }

    @Test
    fun sparseHeadDoesNotPullInEntireSequence() {
        val shots = (1..10).map { shot(it, it - 1) } +
            listOf(shot(11, 10), shot(12, 10), shot(13, 10))

        val groups = burstGroups(shots)
        assertEquals(listOf(10L), groups.keys.toList())
        assertEquals(listOf(10L, 11L, 12L, 13L), groups.getValue(10L).map { it.id })
    }

    @Test
    fun twoSparseSecondsSeparateDenseRuns() {
        val shots = listOf(
            shot(1, 0), shot(2, 0), shot(3, 0),
            shot(4, 1), shot(5, 2),
            shot(6, 3), shot(7, 3), shot(8, 3)
        )

        val groups = burstGroups(shots)
        assertEquals(listOf(1L, 5L), groups.keys.toList())
        assertEquals(shots.take(4), groups.getValue(1L))
        assertEquals(shots.drop(4), groups.getValue(5L))
    }

    @Test
    fun gapGreaterThanOneSecondBreaksGroup() {
        assertTrue(
            burstGroups(listOf(shot(1, 0), shot(2, 0), shot(3, 2))).isEmpty()
        )

        val shots = listOf(
            shot(1, 0), shot(2, 0), shot(3, 0),
            shot(4, 2), shot(5, 2), shot(6, 2)
        )
        val groups = burstGroups(shots)
        assertEquals(listOf(1L, 4L), groups.keys.toList())
        assertEquals(shots.take(3), groups.getValue(1L))
        assertEquals(shots.drop(3), groups.getValue(4L))
    }

    @Test
    fun minuteBoundaryWithinSameDayIsAllowed() {
        assertSingleGroup(
            listOf(
                shot(1, taken = "20261231T125959"),
                shot(2, taken = "20261231T125959"),
                shot(3, taken = "20261231T130000")
            )
        )
    }

    @Test
    fun midnightAlwaysBreaksGroup() {
        val shots = listOf(
            shot(1, taken = "20261231T235959"),
            shot(2, taken = "20261231T235959"),
            shot(3, taken = "20270101T000000")
        )
        assertTrue(burstGroups(shots).isEmpty())
        assertTrue(burstGroups(shots.reversed()).isEmpty())
    }

    @Test
    fun equalClockOnDifferentDatesDoesNotGroup() {
        val shots = listOf(
            shot(1, taken = "20261230T120000"),
            shot(2, taken = "20261230T120000"),
            shot(3, taken = "20261231T120000")
        )
        assertTrue(burstGroups(shots).isEmpty())
    }

    @Test
    fun missingDateOnlyAndInvalidTimesBreakContinuity() {
        for (taken in listOf("", "20261231", "20260230T120000", "20261231T250000")) {
            val shots = listOf(
                shot(1),
                shot(2),
                shot(3, taken = taken),
                shot(4),
                shot(5)
            )
            assertTrue("taken=$taken", burstGroups(shots).isEmpty())
        }
    }

    @Test
    fun missingNumberDoesNotBridgeAdjacentShots() {
        assertTrue(burstGroups(listOf(shot(1), shot(2), shot(4))).isEmpty())
        assertTrue(burstGroups(listOf(shot(4), shot(2), shot(1))).isEmpty())
        assertTrue(
            burstGroups(
                listOf(shot(1), shot(2), shot(3, name = "DSC_ABCD.JPG"), shot(4))
            ).isEmpty()
        )
    }

    @Test
    fun arbitraryShuffleIsNotSortedIntoBurst() {
        assertTrue(
            burstGroups(listOf(shot(1), shot(3), shot(2))).isEmpty()
        )
        assertTrue(
            burstGroups(listOf(shot(1), shot(2), shot(1, id = 100L))).isEmpty()
        )
    }

    @Test
    fun repeatedSerialDoesNotCountAsAnotherExposure() {
        val shots = listOf(
            shot(1),
            shot(2),
            shot(2, id = 20L)
        )
        assertTrue(burstGroups(shots).isEmpty())
    }

    @Test
    fun numberRolloverIsNotAssumed() {
        val shots = listOf(shot(9998), shot(9999), shot(0))
        assertTrue(burstGroups(shots).isEmpty())
    }

    @Test
    fun storageAndParentMustMatch() {
        assertTrue(
            burstGroups(listOf(shot(1), shot(2), shot(3, storage = 2))).isEmpty()
        )
        assertTrue(
            burstGroups(listOf(shot(1), shot(2), shot(3, parent = 11))).isEmpty()
        )
    }

    @Test
    fun differentPrefixesNeverJoin() {
        val shots = listOf(shot(1), shot(2), shot(3, prefix = "_DSC"))
        assertTrue(burstGroups(shots).isEmpty())
    }

    @Test
    fun nativeNamesUseLastFourDecimalDigits() {
        assertSingleGroup(
            listOf(
                shot(8, name = "_DSC0008.JPG"),
                shot(9, name = "_DSC0009.NEF", raw = true),
                shot(10, name = "_DSC0010.jpg")
            )
        )

        assertSingleGroup(
            listOf(
                shot(1, name = "ABC10001.JPG"),
                shot(2, name = "ABC10002.JPG"),
                shot(3, name = "ABC10003.JPG")
            )
        )
    }

    @Test
    fun staNumbersAreHexadecimalIncludingNumericOnlyStems() {
        assertSingleGroup(listOf(sta(0x08), sta(0x09), sta(0x0A)))
        assertSingleGroup(listOf(sta(0x0E), sta(0x0F), sta(0x10)))
        assertSingleGroup(listOf(sta(0xFFFF), sta(0x10000), sta(0x10001)))

        assertTrue(
            burstGroups(listOf(sta(0x08), sta(0x09), sta(0x10))).isEmpty()
        )
    }

    @Test
    fun staDescendingNumbersAndSecondBoundary() {
        assertSingleGroup(
            listOf(sta(0x10001, 1), sta(0x10000, 0), sta(0xFFFF, 0))
        )
    }

    @Test
    fun malformedStaStemDoesNotGroup() {
        val bad = sta(3)
        val invalid = bad.copy(cover = bad.cover.copy(name = "Z_G00003.JPG"))
        assertTrue(burstGroups(listOf(sta(1), sta(2), invalid)).isEmpty())
    }

    @Test
    fun jpegAndNefRemainOneShotWithStableRawFirstId() {
        val shots = (1..3).map { number ->
            val jpeg = shot(number).cover
            val raw = jpeg.copy(
                id = 1000L + number,
                name = jpeg.name.substringBeforeLast('.') + ".NEF",
                raw = true
            )
            Shot(raw.id, jpeg, raw)
        }

        assertTrue(burstGroups(shots.take(2)).isEmpty())
        assertSingleGroup(shots)

        val groups = burstGroups(shots)
        assertEquals(1001L, groups.keys.single())
        assertEquals(3, groups.getValue(1001L).size)
        assertTrue(groups.getValue(1001L).all { it.paired })

        val collapsed = collapseBursts(shots, groups, emptySet())
        assertEquals(1, collapsed.size)
        assertSame(shots.first(), collapsed.first())
        assertSame(shots.first().companionRaw, collapsed.first().companionRaw)
    }

    @Test
    fun pairedRawSuppliesMissingCaptureTime() {
        val shots = (1..3).map { number ->
            val jpeg = shot(number).cover
            val raw = jpeg.copy(
                id = 100L + number,
                name = jpeg.name.substringBeforeLast('.') + ".NEF",
                raw = true
            )
            Shot(jpeg.id, jpeg.copy(taken = ""), raw)
        }
        assertSingleGroup(shots)
    }

    @Test
    fun syntheticCoverCanUseNativePairedStem() {
        val synthetic = sta(0xA0).cover
        val raw = shot(2, name = "DSC_0002.NEF", parent = 0, raw = true).cover
        val paired = Shot(synthetic.id, synthetic, raw)

        assertSingleGroup(
            listOf(shot(1, parent = 0), paired, shot(3, parent = 0))
        )
    }

    @Test
    fun timeDirectionReversalDoesNotMergeWholeChain() {
        val shots = listOf(
            shot(1, 0), shot(2, 0),
            shot(3, 1), shot(4, 1),
            shot(5, 0), shot(6, 0)
        )

        val groups = burstGroups(shots)
        assertEquals(listOf(1L), groups.keys.toList())
        assertEquals(shots.take(4), groups.getValue(1L))
    }

    @Test
    fun consecutiveDenseSecondsCanFormLongBurst() {
        val shots = (1..120).map { shot(it, (it - 1) / 5) }
        assertSingleGroup(shots)
    }

    @Test
    fun collapseAndExpandKeepOriginalObjectsAndOrder() {
        val shots = listOf(
            shot(30, 0),
            shot(10, 2), shot(11, 2), shot(12, 2),
            shot(40, 4),
            shot(20, 6), shot(21, 6), shot(22, 6),
            shot(50, 8)
        )
        val original = shots.toList()
        val groups = burstGroups(shots)

        assertEquals(listOf(10L, 20L), groups.keys.toList())

        val collapsed = collapseBursts(shots, groups, emptySet())
        assertEquals(listOf(30L, 10L, 40L, 20L, 50L), collapsed.map { it.id })
        assertSame(shots[1], collapsed[1])
        assertSame(shots[5], collapsed[3])

        val partial = collapseBursts(shots, groups, setOf(10L))
        assertEquals(
            listOf(30L, 10L, 11L, 12L, 40L, 20L, 50L),
            partial.map { it.id }
        )

        val restored = collapseBursts(shots, groups, setOf(10L, 20L))
        assertEquals(original, restored)
        original.forEachIndexed { index, shot ->
            assertSame(shot, restored[index])
            assertSame(shot, shots[index])
        }

        assertEquals(original, shots)
        assertEquals(3, groups.getValue(10L).size)
        assertEquals(3, groups.getValue(20L).size)
    }

    @Test
    fun emptyGroupsAndUnknownExpandedIdsAreSafe() {
        val shots = listOf(shot(1), shot(2), shot(3))
        val groups = burstGroups(shots)

        assertSame(shots, collapseBursts(shots, emptyMap(), emptySet()))
        assertSame(shots, collapseBursts(shots, groups, setOf(1L)))
        assertEquals(
            listOf(shots.first()),
            collapseBursts(shots, groups, setOf(999L))
        )
        assertTrue(collapseBursts(emptyList(), groups, emptySet()).isEmpty())
        assertFalse(groups.isEmpty())
    }

    @Test
    fun linkedListInputDoesNotRequireRandomAccess() {
        val shots = java.util.LinkedList<Shot>()
        for (number in 1..1000) shots.add(shot(number))

        assertSingleGroup(shots)
        val groups = burstGroups(shots)
        val collapsed = collapseBursts(shots, groups, emptySet())

        assertEquals(1, collapsed.size)
        assertSame(shots.first(), collapsed.first())
        assertEquals(1000, shots.size)
    }
}
