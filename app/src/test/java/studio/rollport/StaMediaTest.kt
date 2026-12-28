package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.ByteBuffer

class StaMediaTest {
    private val jpeg = byteArrayOf(-1, -40, -1, -37, 0, 2, -1, -39)
    private val time = "2026:12:26 07:28:01"

    @Test fun compactJpegUsesOnlyTheMissingTailAndRejectsIncompleteData() {
        val prefix = jpeg.copyOf(6)
        val result = completeSmallJpeg(prefix, 8) { offset, count ->
            assertEquals(6L, offset)
            assertEquals(2, count)
            jpeg.copyOfRange(6, 8)
        }
        assertArrayEquals(jpeg, result)
        assertNull(completeSmallJpeg(prefix, 8) { _, _ -> byteArrayOf(-1) })
        assertNull(completeSmallJpeg(prefix, 8) { _, _ -> byteArrayOf(0, 0) })
        assertSame(jpeg, completeSmallJpeg(jpeg, 8) { _, _ -> error("already complete") })
    }

    @Test fun gridFallbackDoesNotReadRawLargeOrOffscreenOriginals() {
        val prefix = jpeg.copyOf(6)
        for (size in listOf(0L, 3L, 2_097_153L, 0xffffffffL)) {
            assertNull(completeSmallJpeg(prefix, size) { _, _ -> error("unexpected original read") })
        }
        assertNull(completeSmallJpeg(directory(), 4096) { _, _ -> error("RAW read") })
    }

    @Test fun settledJpegFallbackReusesPrefixAndBoundsEachRead() = runBlocking {
        val source = ByteArray(2 * 1024 * 1024 + 321) { it.toByte() }
        jpeg.copyInto(source)
        val photo = makePhoto(10, "Z_00000A.JPG", source.size.toLong(), 0, 0, "")!!
        val head = source.copyOf(96 * 1024)
        val sink = ByteArrayOutputStream()
        var calls = 0
        assertTrue(readMissingPreview(photo, head, sink) { start, size ->
            calls++
            assertEquals(sink.size().toLong(), start)
            assertTrue(size in 1..1024 * 1024)
            source.copyOfRange(start.toInt(), start.toInt() + size)
        })
        assertEquals(2, calls)
        assertArrayEquals(source, sink.toByteArray())
    }

    @Test fun settledFallbackRefusesNegativeOversizeMalformedAndShortData() = runBlocking {
        val photo = makePhoto(11, "Z_00000B.JPG", 4_000_000, 0, 0, "")!!
        val sink = ByteArrayOutputStream()
        for (bad in listOf(photo.copy(raw = true), photo.copy(size = 40_000_000))) {
            assertFalse(readMissingPreview(bad, jpeg, sink) { _, _ -> error("unexpected original read") })
        }
        assertFalse(readMissingPreview(photo, directory(), sink) { _, _ -> error("wrong header") })
        assertEquals(0, sink.size())
        assertFalse(readMissingPreview(photo, jpeg, sink) { _, _ -> byteArrayOf(0) })
        assertEquals(jpeg.size, sink.size())
    }

    private fun directory() = le(224).apply {
        putShort(0x4949).putShort(42).putInt(8)
        putShort(2)
        putShort(274).putShort(3).putInt(1).putInt(6)
        putShort(34665.toShort()).putShort(4).putInt(1).putInt(64)
        putInt(128)
        position(64)
        putShort(1).putShort(36867.toShort()).putShort(2).putInt(20).putInt(92)
        position(92)
        put(time.toByteArray())
        position(128)
        putShort(2)
        putShort(513).putShort(4).putInt(1).putInt(200)
        putShort(514).putShort(4).putInt(1).putInt(jpeg.size)
        position(200)
        put(jpeg)
    }.array()

    private fun app1(bytes: ByteArray): ByteArray {
        val header = ByteBuffer.allocate(12).putShort(0xffd8.toShort()).putShort(0xffe1.toShort())
            .putShort((bytes.size + 8).toShort()).put("Exif".toByteArray()).putShort(0).array()
        return header + bytes
    }

    @Test fun declaredExifEndIsAvailableInTheShortCataloguePrefix() {
        val bytes = app1(directory().copyOf(26321))
        val withJfif = bytes.take(2).toByteArray() + byteArrayOf(-1, -32, 0, 4, 1, 2) + bytes.drop(2)
        val prefix = withJfif.copyOf(4096)
        val range = requireNotNull(jpegTiffRange(prefix))
        assertEquals(18, range.first)
        assertEquals(withJfif.size, range.last + 1)
        assertEquals(4096 - 18, jpegTiff(prefix).size)
        assertArrayEquals(jpeg, embeddedThumb(jpegTiff(withJfif)))
        assertNull(jpegTiffRange(withJfif.copyOf(17)))
        assertNull(jpegTiffRange(byteArrayOf(-1, -40, -1, -31, 0, 1)))
    }

    @Test fun usesTheCameraThumbAndDoesNotAssumeAnAbsoluteApp1Offset() {
        val tiff = directory()
        val direct = app1(tiff)
        val withJfif = direct.take(2).toByteArray() + byteArrayOf(-1, -32, 0, 4, 1, 2) + direct.copyOfRange(2, direct.size)
        assertEquals(6, nefOrientation(jpegTiff(withJfif)))
        assertArrayEquals(jpeg, embeddedThumb(jpegTiff(direct)))
        assertArrayEquals(jpeg, embeddedThumb(jpegTiff(withJfif)))
        assertArrayEquals(jpeg, embeddedThumb(tiff))
        for (size in 0 until 208) assertNull(embeddedThumb(tiff.copyOf(size)))
        assertNull(embeddedThumb(tiff.also { it.little().putInt(138, Int.MAX_VALUE) }))
        assertNull(staPhoto(3, 1, 50, byteArrayOf(1, 2, 3, 4), null))
    }

    @Test fun restoresCachedAPEntryOnlyWhenStorageTimeTypeAndSizeAgree() {
        val prefix = app1(directory())
        val id = 0x091900da
        val stored = Photo(id.toLong(), "DSC_0218.JPG", 1500000, 5568, 3712, "20261226T072802", false, 65537, 120)
        fun read(previous: Photo) = staPhoto(id, 65537, 1500000, prefix, previous)!!
        assertSame(stored, read(stored))
        assertEquals(stored, nativePreviewKey(stored.cacheKey()))
        assertTrue(read(stored.copy(size = 12L)).staAlias)
        assertTrue(read(stored.copy(taken = "20261226T072805")).staAlias)
        assertTrue(read(stored.copy(id = 1L)).staAlias)
        assertTrue(read(stored.copy(storageId = 2)).staAlias)
        assertTrue(read(stored.copy(raw = true)).staAlias)
        assertNull(nativePreviewKey("||../../"))
        assertNull(nativePreviewKey(read(stored.copy(size = 20L)).cacheKey()))
    }

    @Test fun lateStaRawClockRequiresTheSameJpegCaptureAndUnchangedFile() {
        for (id in listOf(0x091900da, 0x291900da)) {
            val fresh = staPhoto(id, 65537, 50000, directory(), null)!!
            val cached = fresh.copy(taken = "")
            val mate = Photo((id xor 0x20000000).toLong(), "DSC_0218.JPG", 10000, 5568, 3712,
                "20261226T072803", false, 65537, 99)
            assertSame(cached, fresh.restoreUndatedStaRaw(cached, mate))
            for (wrong in listOf(null, mate.copy(taken = ""), mate.copy(taken = "20261226T072804"),
                mate.copy(id = mate.id + 1), mate.copy(storageId = 65538), mate.copy(raw = true))) {
                assertSame(fresh, fresh.restoreUndatedStaRaw(cached, wrong))
            }
            for (wrong in listOf(null, cached.copy(size = 50001), cached.copy(raw = false),
                cached.copy(storageId = 65538), cached.copy(id = cached.id + 1),
                cached.copy(name = "DSC_0218.NEF"), cached.copy(taken = "20261226T072813"))) {
                assertSame(fresh, fresh.restoreUndatedStaRaw(wrong, mate))
            }
            val other = fresh.copy(id = 123L)
            assertSame(other, other.restoreUndatedStaRaw(other.copy(taken = ""), mate.copy(id = 123L xor 0x20000000L)))
        }
    }

    private fun pairedPreviewSource() = ByteArray(1_300_457).also { file ->
        directory().copyInto(file)
        file.little().apply {
            putShort(8, 3)
            position(34)
            putShort(330).putShort(4).putInt(1).putInt(308452)
            position(308452)
            putShort(2)
            putShort(513).putShort(4).putInt(1).putInt(309760)
            putShort(514).putShort(4).putInt(1).putInt(990697)
        }
        jpeg.copyInto(file, 309760)
        file[file.lastIndex - 1] = -1
        file[file.lastIndex] = -39
    }

    @Test fun staDetailReadsOnlyOneScreenPreviewAndReusesItsOverlappingPrefix() {
        val file = pairedPreviewSource()
        val jpg = Photo(0x091900da, "DSC_0218.JPG", 9_900_000, 5568, 3712, "20261226T072802", false, 65537)
        val raw = staPhoto(0x291900da, 65537, 26_053_255, file, null)!!.copy(taken = "")
        val shot = Shot(jpg.id, jpg, raw)
        val reads = mutableListOf<Pair<Long, Int>>()
        val preview = requireNotNull(readStaPairPreview(shot, { raw.size }) { start, count ->
            reads.add(start to count)
            file.copyOfRange(start.toInt(), start.toInt() + count)
        })
        assertEquals(6, preview.orientation)
        assertEquals("2026-12-26T07:28:01", preview.info.taken.toString())
        assertArrayEquals(file.copyOfRange(309760, file.size), preview.bytes)
        assertEquals(listOf(0L to 393216, 393216L to 907241), reads)
    }

    @Test fun staDetailRejectsUnrelatedMissingOrTruncatedSidecars() {
        val file = pairedPreviewSource()
        val jpg = Photo(0x091900da, "DSC_0218.JPG", 9_900_000, 5568, 3712, "20261226T072802", false, 65537)
        val raw = staPhoto(0x291900da, 65537, 26_053_255, file, null)!!
        val shot = Shot(jpg.id, jpg, raw)
        for (bad in listOf(shot.copy(companionRaw = null), shot.copy(companionRaw = raw.copy(storageId = 4)),
            shot.copy(companionRaw = raw.copy(id = raw.id + 1)), shot.copy(cover = jpg.copy(size = 150_000)))) {
            assertNull(readStaPairPreview(bad, { error("unnecessary size request") }) { _, _ -> error("unexpected read") })
        }
        assertNull(readStaPairPreview(shot, { raw.size + 1 }) { _, _ -> error("stale file") })
        for (bad in listOf(shot.copy(cover = jpg.copy(taken = "20261226T072900")),
            shot.copy(companionRaw = raw.copy(taken = "20261226T072830")))) {
            assertNull(readStaPairPreview(bad, { raw.size }) { start, count ->
                assertEquals(0L, start)
                file.copyOf(count)
            })
        }
        assertNull(readStaPairPreview(shot, { raw.size }) { _, count -> file.copyOf(count - 1) })
        assertNull(readStaPairPreview(shot, { raw.size }) { start, count ->
            if (start == 0L) file.copyOf(count) else ByteArray(count - 1)
        })
        for (position in listOf(309760, file.lastIndex)) {
            val corrupt = file.copyOf().apply { this[position] = 0 }
            assertNull(readStaPairPreview(shot, { raw.size }) { start, count ->
                corrupt.copyOfRange(start.toInt(), start.toInt() + count)
            })
        }
    }

    @Test fun mergesMixedRouteNamesInBothOrdersWithoutCrossingCards() {
        val jpg = Photo(0x091900da, "DSC_0218.JPG", 10000, 5568, 3712, "20261226T072802", false, 65537, 99)
        val nef = staPhoto(0x291900da, 65537, 50000, directory(), null)!!
        assertEquals("20261226T072801", nef.taken)
        fun shots(a: Photo, b: Photo) = ShotIndex().apply { add(a); add(b) }.snapshot()
        for ((a,b) in listOf(jpg to nef, nef to jpg)) {
            assertTrue(shots(a,b).single().paired)
            assertEquals(jpg, shots(a,b).single().cover)
            assertEquals(2, shots(a,b.copy(storageId = 2)).size)
            assertEquals(2, shots(a,b.copy(taken = "20261226T093516")).size)
        }
        val rawFirst = nef.copy(id = jpg.id, taken = "")
        val jpegSecond = jpg.copy(id = nef.id)
        val paired = shots(rawFirst, jpegSecond).single()
        assertTrue(paired.paired)
        val output = paired.publication(rawFirst)
        assertEquals("DSC_0218.NEF", output.name)
        assertEquals(jpegSecond.taken, output.taken)
        assertEquals(rawFirst, paired.negative)
        assertEquals(rawFirst.id, output.id)
        assertSame(jpegSecond, paired.publication(jpegSecond))
        assertTrue(shots(jpegSecond, rawFirst).single().paired)
        assertFalse(shots(rawFirst, jpegSecond.copy(id = jpegSecond.id + 1)).any { it.paired })
    }

    @Test fun realCardScaleProduces509PairsWithNoUndatedRawDuplicates() {
        val index = ShotIndex()
        for (i in 1L..1277L) {
            val raw = Photo(0x09000000L + i, "Z_$i.NEF", 24000000, 0, 0, "", true, 65537, 0)
            val jpg = Photo(0x29000000L + i, "DSC_$i.JPG", 9100201, 5568, 3712, "20261226T072802", false, 65537, 99)
            if (i <= 509L && i % 2L == 0L) index.add(raw)
            index.add(jpg)
            if (i <= 509L && i % 2L == 1L) index.add(raw)
        }
        val shots = index.snapshot()
        assertEquals(1277, shots.size)
        assertEquals(509, shots.count { it.paired })
        assertTrue(shots.all { it.date != null && !it.cover.raw })
        assertEquals(1277, downloadQueue(shots, DownloadFormat.JPG).size)
        assertEquals(1786, downloadQueue(shots, DownloadFormat.BOTH).map { it.id }.distinct().size)
    }

    @Test fun validatesLengthAndPrivateIpv4() {
        assertEquals(20261226L, le(8).putLong(20261226L).array().nikonSize())
        assertEquals(0xffffffffL, le(4).putInt(-1).array().nikonSize())
        assertThrows(java.io.IOException::class.java) { ByteArray(2).nikonSize() }
        fun ip(s: String) = InetAddress.getByAddress(parseAddress(s)) as Inet4Address
        val local = ip("010.018.005.201")
        assertTrue(local.onLink(ip("10.18.5.150"), 24))
        for (other in listOf("10.18.5.0", "10.18.5.255", "10.18.6.1", "10.18.5.201")) {
            assertFalse(local.onLink(ip(other), 24))
        }
        assertFalse(local.onLink(ip("10.18.5.150"), 0))
    }
}
