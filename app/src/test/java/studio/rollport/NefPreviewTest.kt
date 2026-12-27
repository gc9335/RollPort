package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NefPreviewTest {
    private fun header(order: ByteOrder = ByteOrder.LITTLE_ENDIAN): ByteArray {
        val b = ByteBuffer.allocate(144).order(order)
        b.putShort(if (order == ByteOrder.LITTLE_ENDIAN) 0x4949 else 0x4d4d)
            .putShort(42).putInt(8).putShort(2)
        b.putShort(274).putShort(3).putInt(1).putShort(8).putShort(0)
        b.putShort(330).putShort(4).putInt(2).putInt(40)
        b.position(40)
        b.putInt(64).putInt(96)
        for ((index, pos) in listOf(64, 96).withIndex()) {
            b.position(pos)
            b.putShort(2)
            b.putShort(513).putShort(4).putInt(1).putInt(if (index == 0) 971264 else 257024)
            b.putShort(514).putShort(4).putInt(1).putInt(if (index == 0) 1350653 else 714194)
        }
        return b.array()
    }

    @Test fun usesSmallerEmbeddedJpegAndReadsOrientation() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            assertEquals(NefPreview(257024, 714194, 8), nefPreview(header(order), 19_789_738))
        }
    }

    @Test fun framedRawUsesTheLargerEmbeddedJpeg() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            assertEquals(NefPreview(971264, 1350653, 8), nefPreview(header(order), 19_789_738, forExport = true))
        }
    }

    @Test fun thumbnailOrientationOnlyNeedsTheRootDirectory() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            val root = header(order).copyOf(34)
            assertEquals(8, nefOrientation(root))
            assertEquals(1, nefOrientation(root.copyOf(20)))
        }
    }

    @Test fun rejectsTruncatedAndOutOfBoundsOffsets() {
        assertNull(nefPreview(header(), 500_000))
        for (size in 0..64) assertNull(nefPreview(header().copyOf(size), 19_789_738))
        val corrupt = header()
        corrupt.little().putInt(30, Int.MAX_VALUE)
        assertNull(nefPreview(corrupt, 19_789_738))
        assertNull(nefPreview(ByteArray(512) { -1 }, 12345678))
    }

    @Test fun readsOnlyTheUncachedSuffixOfTheEmbeddedJpeg() {
        val file = ByteArray(80) { it.toByte() }
        val jpeg = NefPreview(20, 40, 1)
        val expected = file.copyOfRange(20, 60)
        val overlap = jpeg.readJpeg(file.copyOf(35)) { start, length ->
            assertEquals(35L, start)
            assertEquals(25, length)
            file.copyOfRange(35, 60)
        }
        assertArrayEquals(expected, overlap)
        assertArrayEquals(expected, jpeg.readJpeg(file) { _, _ -> error("no second read") })
        assertArrayEquals(expected, jpeg.readJpeg(file.copyOf(10)) { start, length ->
            assertEquals(20L, start)
            assertEquals(40, length)
            expected
        })
        assertNull(jpeg.readJpeg(file.copyOf(35)) { _, _ -> ByteArray(24) })
    }
}
