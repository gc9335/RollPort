package studio.rollport

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VisibleJpegTest {
    @get:Rule val tmp = TemporaryFolder()
    private val photo = Photo(42, "one.JPG", VisibleJpeg.STEP + 12L, 2048, 1024, "20261224T091700", false)
    private fun bytes(offset: Long, size: Int) = ByteArray(size) { ((offset + it) % 251).toByte() }

    @Test fun onlyTheForegroundJpegCanOwnThePrefix() {
        val warm = VisibleJpeg(tmp.root)
        val staged = StagedJpegs()
        for (skip in listOf(photo.copy(raw = true), photo.copy(size = 0L), photo.copy(size = VisibleJpeg.MAX_SIZE + 1))) {
            assertFalse(warm.advance(skip, { _, _ -> error("ineligible read") }, staged::retain))
        }
        assertTrue(warm.advance(photo, ::bytes, staged::retain))
        assertEquals(VisibleJpeg.STEP, warm.length(photo))
        assertNull(staged[photo])
        assertEquals(0L, warm.length(photo.copy(name = "else.JPG")))
        assertEquals(0L, warm.length(photo.copy(taken = "")))
        val target = ByteArrayOutputStream()
        assertEquals(VisibleJpeg.STEP, warm.appendTo(photo, target) { assertEquals(it, target.size().toLong()) })
        assertArrayEquals(bytes(0L, VisibleJpeg.STEP.toInt()), target.toByteArray())
        assertFalse(warm.advance(photo, { offset, size ->
            assertEquals(VisibleJpeg.STEP, offset)
            assertEquals(12, size)
            bytes(offset, size)
        }, staged::retain))
        assertArrayEquals(bytes(0L, photo.size.toInt()), staged[photo]!!.readBytes())
        assertEquals(0L, warm.length(photo))
        warm.clear()
        assertNotNull(staged[photo])
        staged.clear()
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    @Test fun rapidPagingCorruptionAndShortReadsNeverMixTwoPhotos() {
        val warm = VisibleJpeg(tmp.root)
        val other = photo.copy(id = 88, name = "other.JPG")
        val staged = StagedJpegs()
        assertTrue(warm.advance(photo, ::bytes, staged::retain))
        assertTrue(warm.advance(other, { offset, _ ->
            assertEquals(0L, offset)
            byteArrayOf(6, 2)
        }, staged::retain))
        assertEquals(0L, warm.length(photo))
        assertEquals(2L, warm.length(other))
        assertEquals(1, tmp.root.listFiles()!!.size)
        assertFalse(warm.advance(other, { _, _ -> null }, staged::retain))
        assertFalse(warm.advance(other, { _, _ -> ByteArray(0) }, staged::retain))
        assertFalse(warm.advance(other, { _, n -> ByteArray(n + 1) }, staged::retain))
        assertEquals(2L, warm.length(other))
        tmp.root.listFiles()!!.single().writeBytes(byteArrayOf(2))
        assertEquals(0L, warm.length(other))
        assertTrue(warm.advance(other, ::bytes, staged::retain))
        warm.clear()
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    @Test fun sharingNeverUsesRemotePathComponentsAndKeepsReadableNames() {
        assertEquals("风景 09", shareStem("风景 09"))
        assertEquals("RollPort", shareStem("../.."))
        assertEquals("tmpJPG", shareStem("/tmp/..\\JPG"))
        assertEquals(64, shareStem("X".repeat(128)).length)
    }
}
