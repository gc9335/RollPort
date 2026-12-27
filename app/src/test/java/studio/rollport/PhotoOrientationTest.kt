package studio.rollport

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class PhotoOrientationTest {
    private fun root(angle: Int, order: ByteOrder = ByteOrder.BIG_ENDIAN): ByteArray {
        return ByteBuffer.allocate(26).order(order)
            .putShort(if (order == ByteOrder.BIG_ENDIAN) 0x4d4d else 0x4949)
            .putShort(42).putInt(8).putShort(1)
            .putShort(274).putShort(3).putInt(1).putShort(angle.toShort()).putShort(0).putInt(0).array()
    }

    private fun jpeg(tiff: ByteArray, size: Int = tiff.size + 8): ByteArray =
        byteArrayOf(-1, -40, -1, -32, 0, 4, 1, 2, // SOI, APP0
            -1, -31, 0, 5, 88, 77, 80, // separate XMP APP1
            -1, -1, -31, (size ushr 8).toByte(), size.toByte(), 69, 120, 105, 102, 0, 0) + tiff

    @Test fun findsAllOrientationsAfterJfifAndXmpAndInRawFiles() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            for (angle in 1..8) {
                val tiff = root(angle, order)
                assertEquals(angle, sourceOrientation(tiff))
                assertEquals(angle, sourceOrientation(jpeg(tiff)))
                assertEquals(angle, sourceOrientation(jpeg(tiff, 58_000)))
            }
        }
    }

    @Test fun neverTreatsImageDataOrAFollowingSegmentAsTiff() {
        val tiff = root(6)
        assertArrayEquals(tiff, jpegTiff(jpeg(tiff) + ByteArray(100_000)))
        assertNull(sourceOrientation(jpeg(tiff, 8)))
        assertNull(sourceOrientation(byteArrayOf(-1, -40, -1, -38) + jpeg(tiff)))
        assertNull(sourceOrientation(byteArrayOf(-1, -40, -1, -31, 0, 1) + jpeg(tiff)))
        assertNull(sourceOrientation(byteArrayOf(0, 0) + jpeg(tiff).drop(2).toByteArray()))
    }

    @Test fun badOrMissingTagIsDistinctFromUpright() {
        val bytes = jpeg(root(6))
        for (n in 0 until bytes.size - 4) assertNull(sourceOrientation(bytes.copyOf(n)))
        assertNull(sourceOrientation(root(0)))
        assertNull(sourceOrientation(root(9)))
        assertNull(sourceOrientation(root(6).also { it[13] = 4 }))
        assertNull(sourceOrientation(root(6).also { it[17] = 2 }))
        assertEquals(1, sourceOrientation(root(1)))
    }

    @Test fun correctsBareThumbnailsWithoutRotatingAlreadyUprightPixelsTwice() {
        for (angle in 5..8) {
            assertEquals(angle, previewOrientation(320, 213, null, angle))
            assertEquals(angle, previewOrientation(320, 213, 1, angle))
            assertEquals(1, previewOrientation(213, 320, null, angle))
            assertEquals(1, previewOrientation(213, 320, 1, angle))
            assertEquals(1, previewOrientation(213, 320, angle, angle))
        }
        assertEquals(8, previewOrientation(640, 426, 8, 6))
        assertEquals(3, previewOrientation(640, 426, null, 3))
        assertEquals(1, previewOrientation(640, 426, null, null))
    }

    private class TestCamera : Camera {
        var known: Int? = null
        var refused = false
        val requests = mutableListOf<Int>()
        override val identity = "test"
        override val model = "Z 30"
        override fun knownOrientation(handle: Int) = known
        override fun part(handle: Int, offset: Long, size: Int): ByteArray {
            assertEquals(12, handle)
            assertEquals(0L, offset)
            requests.add(size)
            if (refused) throw CameraResponse(0x200f, 0x9431)
            return byteArrayOf()
        }
        override fun close() = Unit
        override fun handles(): IntArray = error("unexpected catalogue read")
        override fun info(handle: Int): Photo? = error("unexpected metadata read")
        override fun thumbnail(handle: Int, dense: Boolean): ByteArray? = error("unexpected thumbnail")
        override fun copy(photo: Photo, output: OutputStream, progress: (Long) -> Unit) = error("unexpected original")
    }

    @Test fun reusesStaMetadataAndLimitsFallbackToOneSmallPrefix() {
        val camera = TestCamera()
        val photo = Photo(12, "DSC_0012.JPG", 14_000_000, 5568, 3712, "", false)
        camera.known = 6
        assertEquals(6, camera.readOrientation(photo))
        assertTrue(camera.requests.isEmpty())
        camera.known = null
        assertNull(camera.readOrientation(photo))
        camera.refused = true
        assertNull(camera.readOrientation(photo.copy(size = 400)))
        assertEquals(listOf(4096, 400), camera.requests)
    }
}
