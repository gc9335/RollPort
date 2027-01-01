package studio.rollport

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

class ImportBatchTest {
    private val jpeg = Photo(8, "DSC_0001.JPG", 1300, 48, 32, "20261225T130000", false, 5, 10)
    private val raw = jpeg.copy(id = 7, name = "DSC_0001.NEF", raw = true, size = 8400)
    private val pair = Shot(raw.id, jpeg, raw)
    private val single = Shot(9, jpeg.copy(id = 9, name = "DSC_0002.JPG"))
    private val shots = listOf(pair, single)
    private val batch = ImportBatch.create("Z30/first", "card", shots, DownloadFormat.BOTH)!!

    private fun encode(value: ImportBatch): ByteArray {
        val output = ByteArrayOutputStream()
        value.writeTo(output)
        return output.toByteArray()
    }

    private fun decode(bytes: ByteArray): ImportBatch? =
        ImportBatch.readFrom(ByteArrayInputStream(bytes))

    private fun roundTrip(value: ImportBatch): ImportBatch = decode(encode(value))!!

    private fun rewriteDigest(bytes: ByteArray): ByteArray {
        val payloadSize = bytes.size - 32
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes, 0, payloadSize)
        digest.digest().copyInto(bytes, payloadSize)
        return bytes
    }

    @Test fun retryOnlyUnpublishedFilesInOriginalOrder() {
        assertEquals(listOf(jpeg, single.cover, raw), batch.files)
        val retry = batch.without(setOf(jpeg.id))!!
        assertEquals(listOf(single.cover, raw), retry.files)
        assertEquals(listOf(raw), retry.without(setOf(single.cover.id))!!.files)
        assertNull(retry.without(setOf(single.cover.id, raw.id)))
        assertEquals(1, batch.shotsWritten(setOf(raw.id, jpeg.id)))
        assertEquals(2, batch.shotsWritten(setOf(raw.id, single.cover.id)))
        assertSame(batch, batch.without(emptySet()))
    }

    @Test fun changedCardCameraOrFolderCannotTakeOverRetry() {
        assertTrue(batch.matches("Z30/first", "card", shots.reversed()))
        assertFalse(batch.matches("Z30/second", "card", shots))
        assertFalse(batch.matches("Z30/first", null, shots))
        assertFalse(batch.matches("Z30/first", "card", listOf(pair)))
        val retry = batch.without(setOf(jpeg.id, single.id))!!
        assertTrue(retry.matches("Z30/first", "card", listOf(Shot(raw.id, raw))))
        for (changed in listOf(
            raw.copy(id = 13), raw.copy(name = "NEW.NEF"), raw.copy(parentId = 15),
            raw.copy(size = 8401), raw.copy(storageId = 6), raw.copy(taken = "20261226T130000")
        )) {
            assertFalse(retry.matches("Z30/first", "card", listOf(pair.copy(companionRaw = changed))))
        }
    }

    @Test fun jpegRequestCannotExpandIntoRawOnReconnect() {
        val first = ImportBatch.create("z", null, listOf(Shot(8, jpeg)), DownloadFormat.JPG)!!
        assertTrue(first.matches("z", null, shots))
        assertEquals(listOf(jpeg), first.files)
        assertNull(ImportBatch.create("z", null, listOf(Shot(7, raw)), DownloadFormat.JPG))
    }

    @Test fun preservesBorrowedStaNameAfterPublishedMateDropsOut() {
        val alias = raw.copy(name = "Z_00000007.NEF", parentId = 0, width = 0, height = 0, taken = "")
        val retry = ImportBatch.create("z", null, listOf(Shot(7, jpeg, alias)), DownloadFormat.BOTH)!!
            .without(setOf(jpeg.id))!!
        assertEquals(alias, retry.files.single())
        assertEquals("DSC_0001.NEF", retry.published(alias).name)
        assertEquals(jpeg.taken, retry.published(alias).taken)
    }

    @Test fun failingWriteCanBeRetriedWithoutRewritingCommittedFiles() = runBlocking {
        for (overlap in listOf(false, true)) {
            val published = linkedSetOf<Long>()
            val reads = mutableListOf<Long>()
            val first = ImportBatch.create("z", null, listOf(pair), DownloadFormat.BOTH)!!
            try {
                downloadInOrder(first.files, overlap) { _, photo, beforePublish ->
                    reads.add(photo.id)
                    if (photo.raw) throw IOException("link lost")
                    beforePublish()
                    published.add(photo.id)
                }
                fail("interruption expected")
            } catch (_: IOException) {
                assertEquals(setOf(jpeg.id), published)
            }
            val remaining = first.without(published)!!
            downloadInOrder(remaining.files, overlap) { _, photo, beforePublish ->
                reads.add(photo.id)
                beforePublish()
                assertTrue(published.add(photo.id))
            }
            assertEquals(listOf(jpeg.id, raw.id, raw.id), reads)
            assertNull(remaining.without(published))
        }
    }

    @Test fun roundTripPreservesBothFormatsAndShotOwnership() {
        val restored = roundTrip(batch)

        assertEquals("Z30/first", restored.camera)
        assertEquals(listOf(jpeg, single.cover, raw), restored.files)
        assertEquals(1, restored.shotsWritten(setOf(jpeg.id, raw.id)))
        assertEquals(2, restored.shotsWritten(setOf(jpeg.id, single.id, raw.id)))
        assertEquals(0, restored.shotsWritten(setOf(123456L)))
        assertTrue(restored.matches("Z30/first", "card", shots.reversed()))
        assertSame(restored, restored.without(emptySet()))
        assertArrayEquals(encode(batch), encode(restored))
    }

    @Test fun roundTripPersistsOnlyRemainingFilesInQueueOrder() {
        val partial = batch.without(setOf(jpeg.id))!!
        val restored = roundTrip(partial)

        assertEquals(listOf(single.cover, raw), restored.files)
        assertEquals(0, restored.shotsWritten(setOf(jpeg.id)))
        assertEquals(2, restored.shotsWritten(setOf(single.id, raw.id)))
        assertTrue(restored.matches("Z30/first", "card", listOf(single, Shot(raw.id, raw))))
        assertFalse(restored.matches("Z30/first", "card", listOf(single)))

        val last = roundTrip(restored.without(setOf(single.id))!!)
        assertEquals(listOf(raw), last.files)
        assertEquals(0, last.shotsWritten(setOf(jpeg.id, single.id)))
        assertEquals(1, last.shotsWritten(setOf(raw.id)))
        assertNull(last.without(setOf(raw.id)))
    }

    @Test fun restoredJpegOnlyRequestCannotExpandIntoRaw() {
        val original = ImportBatch.create("z", null, listOf(pair), DownloadFormat.JPG)!!
        val restored = roundTrip(original)

        assertEquals(listOf(jpeg), restored.files)
        assertTrue(restored.matches("z", null, shots))
        assertEquals(1, restored.shotsWritten(setOf(jpeg.id)))
        assertEquals(0, restored.shotsWritten(setOf(raw.id)))
        assertNull(restored.without(setOf(jpeg.id)))
    }

    @Test fun restoredBatchRejectsChangedCameraFolderOrAnyPhotoField() {
        val restored = roundTrip(batch.without(setOf(jpeg.id, single.id))!!)

        assertTrue(restored.matches("Z30/first", "card", listOf(Shot(raw.id, raw))))
        assertFalse(restored.matches("Z30/second", "card", shots))
        assertFalse(restored.matches("Z30/first", "other", shots))
        assertFalse(restored.matches("Z30/first", null, shots))
        assertFalse(restored.matches("Z30/first", "", shots))
        assertFalse(restored.matches("Z30/first", "card", emptyList()))

        for (changed in listOf(
            raw.copy(id = 13),
            raw.copy(name = "NEW.NEF"),
            raw.copy(size = raw.size + 1),
            raw.copy(width = raw.width + 1),
            raw.copy(height = raw.height + 1),
            raw.copy(taken = "20261226T130000"),
            raw.copy(raw = false),
            raw.copy(storageId = 6),
            raw.copy(parentId = 15)
        )) {
            assertFalse(
                "Changed photo accepted: $changed",
                restored.matches("Z30/first", "card", listOf(Shot(changed.id, changed)))
            )
        }
    }

    @Test fun roundTripPreservesStaPublicationWithoutCompletedMate() {
        val alias = raw.copy(
            name = "Z_00000007.NEF",
            parentId = 0,
            width = 0,
            height = 0,
            taken = ""
        )
        val original = ImportBatch.create(
            "z", null, listOf(Shot(7, jpeg, alias)), DownloadFormat.BOTH
        )!!
        val restored = roundTrip(original.without(setOf(jpeg.id))!!)
        val published = alias.copy(name = "DSC_0001.NEF", taken = jpeg.taken)

        assertEquals(listOf(alias), restored.files)
        assertEquals(published, restored.published(alias))
        assertEquals(0, restored.shotsWritten(setOf(jpeg.id)))
        assertEquals(1, restored.shotsWritten(setOf(alias.id)))
        assertTrue(restored.matches("z", null, listOf(Shot(alias.id, alias))))
        assertFalse(restored.matches("z", null, listOf(Shot(alias.id, published))))

        val second = roundTrip(restored)
        assertEquals(listOf(alias), second.files)
        assertEquals(published, second.published(alias))
    }

    @Test fun roundTripPreservesJpegAliasAndOmitsCompletedAlias() {
        val alias = jpeg.copy(
            name = "Z_00000008.JPG",
            parentId = 0,
            width = 0,
            height = 0,
            taken = ""
        )
        val original = ImportBatch.create(
            "z", null, listOf(Shot(raw.id, alias, raw)), DownloadFormat.BOTH
        )!!
        val restored = roundTrip(original)

        assertEquals(listOf(alias, raw), restored.files)
        assertEquals(alias.copy(name = jpeg.name, taken = raw.taken), restored.published(alias))
        assertEquals(1, restored.shotsWritten(setOf(alias.id, raw.id)))

        val remaining = roundTrip(restored.without(setOf(alias.id))!!)
        assertEquals(listOf(raw), remaining.files)
        assertEquals(alias, remaining.published(alias))
        assertEquals(0, remaining.shotsWritten(setOf(alias.id)))
    }

    @Test fun identicalNamesDoNotMergeDistinctFilesOrOwners() {
        val other = jpeg.copy(id = 81, storageId = 6, parentId = 18)
        val selected = listOf(Shot(jpeg.id, jpeg), Shot(other.id, other))
        val restored = roundTrip(
            ImportBatch.create("z", "folder", selected, DownloadFormat.JPG)!!
        )

        assertEquals(listOf(jpeg, other), restored.files)
        assertEquals(2, restored.shotsWritten(setOf(jpeg.id, other.id)))
        assertFalse(restored.matches("z", "folder", listOf(selected.first())))
        assertFalse(restored.matches("z", "folder", listOf(selected.last())))
        assertTrue(restored.matches("z", "folder", selected.reversed()))
        assertEquals(listOf(other), restored.without(setOf(jpeg.id))!!.files)
    }

    @Test fun roundTripPreservesUnicodeLargeValuesAndNullVersusEmptyFolder() {
        val identity = "尼康/Z30\u0000📷"
        val photo = jpeg.copy(
            id = 0xffff_ffffL,
            name = "旅行_📷\u0000.JPG",
            size = 5_000_000_000L,
            width = 8256,
            height = 5504,
            taken = "",
            storageId = Int.MIN_VALUE,
            parentId = -1
        )
        val selected = listOf(Shot(photo.id, photo))

        for (folder in listOf(null, "", "content://目录/相册%20一")) {
            val restored = roundTrip(
                ImportBatch.create(identity, folder, selected, DownloadFormat.JPG)!!
            )
            assertEquals(identity, restored.camera)
            assertEquals(listOf(photo), restored.files)
            assertEquals(photo, restored.published(photo))
            assertTrue(restored.matches(identity, folder, selected))
            assertFalse(restored.matches(identity, if (folder == null) "" else null, selected))
        }
    }

    @Test fun rejectsEveryTruncatedPrefixAndExtraTrailingBytes() {
        val bytes = encode(batch)

        for (length in 0 until bytes.size) {
            assertNull("Accepted prefix of length $length", decode(bytes.copyOf(length)))
        }

        assertNull(decode(bytes + byteArrayOf(0)))
        assertNull(decode(bytes + bytes))
        assertNotNull(decode(bytes))
    }

    @Test fun rejectsSingleByteTamperingThroughoutPayloadAndDigest() {
        val bytes = encode(batch)

        for (index in bytes.indices) {
            val changed = bytes.copyOf()
            changed[index] = (changed[index].toInt() xor 1).toByte()
            assertNull("Accepted tampering at byte $index", decode(changed))
        }
    }

    @Test fun rejectsInvalidHeaderLengthsCountsAndFlagsEvenWithValidDigest() {
        val original = ImportBatch.create(
            "", null, listOf(Shot(jpeg.id, jpeg)), DownloadFormat.JPG
        )!!
        val bytes = encode(original)

        fun changedInt(offset: Int, value: Int): ByteArray {
            val changed = bytes.copyOf()
            ByteBuffer.wrap(changed).putInt(offset, value)
            return rewriteDigest(changed)
        }

        fun changedByte(offset: Int, value: Int): ByteArray {
            val changed = bytes.copyOf()
            changed[offset] = value.toByte()
            return rewriteDigest(changed)
        }

        assertNull(decode(changedInt(0, 0)))
        assertNull(decode(changedInt(4, 0)))
        assertNull(decode(changedInt(4, 2)))

        for (length in listOf(-1, 32_769, Int.MAX_VALUE)) {
            assertNull(decode(changedInt(8, length)))
            assertNull(decode(changedInt(25, length)))
        }

        for (count in listOf(-1, 0, 100_001, Int.MAX_VALUE)) {
            assertNull(decode(changedInt(13, count)))
        }

        val rawFlagOffset = 17 + 8 + 4 + jpeg.name.length * 2 +
            8 + 4 + 4 + 4 + jpeg.taken.length * 2
        val aliasFlagOffset = rawFlagOffset + 1 + 4 + 4 + 8

        for (flag in listOf(2, 255)) {
            assertNull(decode(changedByte(12, flag)))
            assertNull(decode(changedByte(rawFlagOffset, flag)))
            assertNull(decode(changedByte(aliasFlagOffset, flag)))
        }

        assertNotNull(decode(bytes))
    }

    @Test fun rejectsDuplicateFileIdsEvenWithValidDigest() {
        val other = jpeg.copy(id = 99)
        val original = ImportBatch.create(
            "", null, listOf(Shot(jpeg.id, jpeg), Shot(other.id, other)), DownloadFormat.JPG
        )!!
        val bytes = encode(original)
        val firstRecordOffset = 17
        val recordSize = (bytes.size - 32 - firstRecordOffset) / 2
        val changed = bytes.copyOf()

        ByteBuffer.wrap(changed).putLong(firstRecordOffset + recordSize, jpeg.id)

        assertNotNull(decode(bytes))
        assertNull(decode(rewriteDigest(changed)))
    }

    @Test fun rejectsOversizedTextOnWrite() {
        val oversized = ImportBatch.create(
            "x".repeat(32_769), null, listOf(single), DownloadFormat.JPG
        )!!

        try {
            encode(oversized)
            fail("Oversized camera identity accepted")
        } catch (_: IOException) {
        }
    }

    @Test fun enforcesCumulativeTextBudgetOnWrite() {
        val longName = "a".repeat(32_768)
        val selected = List(129) { index ->
            val photo = jpeg.copy(id = index.toLong() + 1, name = longName, taken = "")
            Shot(photo.id, photo)
        }
        val oversized = ImportBatch.create("", null, selected, DownloadFormat.JPG)!!
        val sink = object : OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
        }

        try {
            oversized.writeTo(sink)
            fail("Cumulative text budget exceeded without error")
        } catch (_: IOException) {
        }
    }

    @Test fun callerOwnsStreamsOnSuccessAndFailure() {
        val output = object : ByteArrayOutputStream() {
            var closed = false

            override fun close() {
                closed = true
                super.close()
            }
        }

        batch.writeTo(output)
        assertFalse(output.closed)

        for (bytes in listOf(output.toByteArray(), byteArrayOf(1, 2, 3))) {
            val input = object : ByteArrayInputStream(bytes) {
                var closed = false

                override fun close() {
                    closed = true
                    super.close()
                }
            }

            val restored = ImportBatch.readFrom(input)
            if (bytes.size == 3) assertNull(restored) else assertNotNull(restored)
            assertFalse(input.closed)
        }

        val failingOutput = object : OutputStream() {
            var closed = false

            override fun write(value: Int) {
                throw IOException("disk full")
            }

            override fun close() {
                closed = true
            }
        }

        try {
            batch.writeTo(failingOutput)
            fail("Write failure was swallowed")
        } catch (error: IOException) {
            assertEquals("disk full", error.message)
        }
        assertFalse(failingOutput.closed)
    }

    @Test fun supportsShortReadsWithoutDependingOnAvailable() {
        val input = object : ByteArrayInputStream(encode(batch)) {
            override fun available(): Int = 0

            override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                super.read(bytes, offset, minOf(length, 3))
        }

        val restored = ImportBatch.readFrom(input)!!
        assertEquals(batch.files, restored.files)
        assertEquals(1, restored.shotsWritten(setOf(jpeg.id, raw.id)))
    }

    @Test fun readFailureReturnsNullWithoutClosingInput() {
        val input = object : InputStream() {
            var closed = false

            override fun read(): Int {
                throw IOException("read failure")
            }

            override fun close() {
                closed = true
            }
        }

        assertNull(ImportBatch.readFrom(input))
        assertFalse(input.closed)
    }
}
