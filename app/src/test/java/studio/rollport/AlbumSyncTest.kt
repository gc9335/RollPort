package studio.rollport

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AlbumSyncTest {
    @Test fun refreshRemovesDeletedLocalCopiesAndPreservesNewArrivals() {
        assertEquals(setOf(2L, 3L, 4L), reconcileSaved(
            current = setOf(1L, 2L, 3L), checked = setOf(1L, 2L), found = setOf(2L, 4L),
            publishedDuringCheck = false))
    }

    @Test fun aConcurrentSaveCannotBeUndoneByAnOlderQuery() {
        val live = setOf(1L, 2L)
        assertEquals(live, reconcileSaved(live, live, emptySet(), publishedDuringCheck = true))
        assertEquals(emptySet<Long>(), reconcileSaved(live, live, emptySet(), publishedDuringCheck = false))
    }
    private fun shot(handle: Int, slot: Int = 1) = requireNotNull(makePhoto(
        handle, "DSC_$handle.JPG", 7_500_000, 5568, 3712, "20261226T174231", slot, 98
    ))

    @Test fun cacheKeyRetainsTheExactLegacyEightFieldEncoding() {
        val files = listOf(
            shot(34),
            shot(-1),
            shot(1).copy(
                storageId = Int.MIN_VALUE,
                parentId = Int.MAX_VALUE,
                id = 4294967295L,
                name = "归片|测试 01.NEF",
                size = Long.MAX_VALUE,
                taken = "",
                width = 0,
                height = 1,
                raw = true
            ),
            shot(2).copy(
                storageId = 0,
                parentId = 0,
                id = 0L,
                name = "",
                size = 0L,
                taken = "20261231T235959|01",
                width = Int.MAX_VALUE,
                height = 0
            )
        )
        for (file in files) {
            val legacy = with(file) {
                listOf(storageId, parentId, id, name, size, taken, width, height).joinToString("|")
            }
            assertEquals(legacy, file.cacheKey())
            assertArrayEquals(legacy.toByteArray(Charsets.UTF_8), file.cacheKey().toByteArray(Charsets.UTF_8))
            assertEquals(file.cacheKey(), file.copy(raw = !file.raw).cacheKey())
        }
        assertEquals("1|98|34|DSC_34.JPG|7500000|20261226T174231|5568|3712", shot(34).cacheKey())
    }

    @Test fun savedMarksCheck509FileSizesInTwoProviderQueries() {
        val calls = mutableListOf<Int>()
        val marked = verifiedDownloads((1..509).asSequence().map { it + 1000L to shot(it) }, { ids ->
            calls.add(ids.size)
            ids.filterNot { it == 1001L || it == 1509L }
                .associateWith { if (it == 1257L) 1234L else 7_500_000L }
        }) { error("successful query must not retry per file") }
        assertEquals(listOf(256, 253), calls)
        assertEquals((2L..508L).toSet() - 257L, marked)
    }

    @Test fun providerRejectingBulkQueriesFallsBackOnlyForTheAffectedChunk() {
        val checked = mutableListOf<Long>()
        val matches = verifiedDownloads((1..260).asSequence().map { it.toLong() to shot(it) }, { ids ->
            if (ids.first() == 1L) mapOf(255L to 7_500_000L) else null
        }) {
            checked.add(it.id)
            it.id == 259L
        }
        assertEquals(listOf(257L, 258L, 259L, 260L), checked)
        assertEquals(setOf(255L, 259L), matches)
    }

    @Test fun warmCameraOnlyProbesThreeOutOf1786Files() = runBlocking {
        val files = (1..1786).associateWith { shot(it) }
        val reads = mutableListOf<Int>()
        val outcome = reconcileAlbum(files.keys.toIntArray(), files) { reads.add(it); files[it] }
        assertEquals(listOf(1786, 893, 1), reads)
        assertEquals(files, outcome.reused)
        assertTrue(outcome.pending.isEmpty())
        assertTrue(outcome.removed.isEmpty())
    }

    @Test fun newAndRemovedHandlesAreIndependentOfOrder() = runBlocking {
        val old = mapOf(11 to shot(11), 15 to shot(15), 8 to null, 4 to shot(4))
        val result = reconcileAlbum(intArrayOf(23, 11, 88, 8, 4, 88), old) { old[it] }
        assertEquals(listOf(88, 23), result.pending)
        assertEquals(setOf(4, 8, 11), result.reused.keys)
        assertEquals(setOf(15), result.removed)
        assertFalse(8 in result.checked)
    }

    @Test fun changedCardDiscardsOnlyItsOwnStorageAndKeepsProbes() = runBlocking {
        val old = (1..10).associateWith { shot(it, if (it > 5) 2 else 1) }
        val changed = shot(3).copy(name = "NEW.JPG")
        val outcome = reconcileAlbum((1..10).toList().toIntArray(), old) {
            if (it == 3) changed else old[it]
        }
        assertEquals((6..10).toSet(), outcome.reused.keys)
        assertEquals((1..5).toSet(), outcome.removed)
        assertEquals(listOf(5, 4, 3, 2, 1), outcome.pending)
        assertEquals(changed, outcome.checked[3])
        assertEquals(old[5], outcome.checked[5])
    }

    @Test fun interruptedImportCanResumeAndUsesUnsignedHandles() = runBlocking {
        val newest = shot(-1)
        assertEquals(4294967295L, newest.id)
        val result = reconcileAlbum(intArrayOf(10, 45, -1), mapOf(-1 to newest)) { newest }
        assertEquals(listOf(45, 10), result.pending)
        assertEquals(setOf(-1), result.checked.keys)
        assertEquals(newest, result.reused[-1])
    }

    @Test fun freshAndEmptyCardsNeverReuseGhostEntries() = runBlocking {
        val first = reconcileAlbum(intArrayOf(2, 1), emptyMap()) { error("No probes on first connection") }
        assertEquals(listOf(1, 2), first.pending)
        val empty = reconcileAlbum(intArrayOf(), mapOf(2 to shot(2), 1 to null)) { error("No card") }
        assertEquals(setOf(1, 2), empty.removed)
        assertTrue(empty.reused.isEmpty())
        val folders = reconcileAlbum(intArrayOf(1), mapOf(1 to null)) { error("No image sentinel") }
        assertEquals(listOf(1), folders.pending)
    }

    @Test fun sameJpegKeepsThumbnailWhenItsRawPartnerIsResolved() {
        val file = shot(34)
        val raw = shot(35).copy(raw = true, name = "DSC_34.NEF")
        val index = ShotIndex()
        index.add(file)
        val before = index.snapshot().single()
        index.add(raw)
        val after = index.snapshot().single()
        assertTrue(after.paired)
        assertEquals(before.cover.cacheKey(), after.cover.cacheKey())
        assertNotEquals(file.cacheKey(), file.copy(taken = "20270105T013344").cacheKey())
        assertNotEquals(file.cacheKey(), file.copy(parentId = 102).cacheKey())
        assertNotEquals(file.cacheKey(), file.copy(size = 7_500_001).cacheKey())
    }
}
