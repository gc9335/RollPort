package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NefInfoTest {
    private fun prefix(order: ByteOrder): ByteArray {
        val b = ByteBuffer.allocate(350).order(order)
        fun tag(key: Int, type: Int, count: Int, offset: Int) {
            b.putShort(key.toShort()).putShort(type.toShort()).putInt(count)
            if (type == 3) b.putShort(offset.toShort()).putShort(0) else b.putInt(offset)
        }
        b.putShort(if (order == ByteOrder.LITTLE_ENDIAN) 0x4949 else 0x4d4d)
            .putShort(42).putInt(8).putShort(3)
        tag(272, 2, 11, 48)
        tag(273, 4, 1, 198312) // Thumbnail strip outside the prefix.
        tag(34665, 4, 1, 64)
        b.position(48)
        b.put("NIKON Z 30".toByteArray())
        b.position(64)
        b.putShort(6)
        tag(33434, 5, 1, 160)
        tag(33437, 5, 1, 168)
        tag(34855, 3, 1, 1800)
        tag(36867, 2, 20, 192)
        tag(37386, 5, 1, 176)
        tag(42036, 2, 40, 224)
        b.position(160)
        b.putInt(1).putInt(60).putInt(63).putInt(10).putInt(50).putInt(1)
        b.position(192)
        b.put("2022:07:26 15:56:46".toByteArray())
        b.position(224)
        b.put("NIKKOR Z DX 16-50mm f/3.5-6.3 VR".toByteArray())
        return b.array()
    }

    @Test fun rawDirectoryWorksWithoutPixelDataMakerNoteOrThumbnail() {
        for (order in listOf(ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN)) {
            val result = nefInfo(prefix(order))
            assertEquals("NIKON Z 30", result.camera)
            assertEquals("NIKKOR Z DX 16-50mm f/3.5-6.3 VR", result.lens)
            assertEquals(listOf("50mm", "f/6.3", "1/60s", "ISO 1800"), result.settings)
            assertEquals("2022-07-26T15:56:46", result.taken.toString())
        }
    }

    @Test fun invalidFieldDoesNotHideRemainingFieldsOrEscapeTheBuffer() {
        val bytes = prefix(ByteOrder.LITTLE_ENDIAN)
        for (i in bytes.indices) nefInfo(bytes.copyOf(i))
        bytes.little().putInt(164, 0).putInt(66 + 3 * 12 + 8, Int.MAX_VALUE)
        val result = nefInfo(bytes)
        assertEquals("", result.shutter)
        assertNull(result.taken)
        assertEquals("ISO 1800", result.iso)
        assertEquals("", nefInfo(bytes.little().putInt(4, -1).array()).camera)
    }
}
