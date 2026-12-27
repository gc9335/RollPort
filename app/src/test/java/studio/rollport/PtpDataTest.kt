package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class PtpDataTest {
    @Test fun decodeSizesStartAtOne() {
        assertEquals(1, sampleSize(160, 360))
        assertEquals(1, sampleSize(360, 360))
        assertEquals(16, sampleSize(5568, 360))
        assertEquals(4, sampleSize(5568, 1800))
    }

    @Test fun validAndInvalidWifiTargets() {
        assertArrayEquals(byteArrayOf(-64, -88, 1, 1), parseAddress("192.168.1.1"))
        assertArrayEquals(byteArrayOf(10, 0, 2, 2), parseAddress("10.0.2.2"))
        for (ip in listOf("10..2.2", "999.1.1.1", "-1.0.0.0", "localhost", "1.1.1.1", "172.32.0.1")) {
            assertThrows(IOException::class.java) { parseAddress(ip) }
        }
    }

    @Test fun listsUseUnsignedHandlesAndBoundedCounts() {
        val data = byteArrayOf(2,0,0,0, 3,0,0,0, -1,-1,-1,-1)
        assertArrayEquals(intArrayOf(3, -1), data.ids())
        assertThrows(IOException::class.java) { data.copyOf(10).ids() }
        assertThrows(IOException::class.java) { byteArrayOf(-1,-1,-1,-1).ids() }
        assertThrows(IOException::class.java) { ByteArray(0).ids() }
    }

    @Test fun objectInfoReadsUtf16AndFullUnsignedSize() {
        val b = le(130)
        b.position(4)
        b.putShort(0x3800)
        b.position(8)
        b.putInt(-4)
        b.position(26)
        b.putInt(5568).putInt(3712)
        b.position(52)
        for (s in listOf("海边.NEF", "20261216T235917")) {
            b.put((s.length+1).toByte()).put((s + "\u0000").toByteArray(Charsets.UTF_16LE))
        }
        assertEquals(Photo(4294967294L, "海边.NEF", 4294967292L, 5568, 3712,
            "20261216T235917", true), b.array().photo(-2))
        assertThrows(IOException::class.java) { b.array().copyOf(55).photo(-2) }
        b.putShort(4, 0x3001)
        assertNull(b.array().photo(3))
    }

    @Test fun ignoreUnsafeFilenamesAndUnsupportedMedia() {
        listOf("../bad.jpg", "DCIM\\bad.jpg", ".hidden.jpg", "x.mov", "a.tif", "noext", "a\u0000.jpg")
            .forEach { assertNull(makePhoto(1, it, 99L, 1, 1, "")) }
        assertNull(makePhoto(1, "blank.jpg", 0, 1, 1, ""))
        assertNotNull(makePhoto(1, "image.JpEg", 99L, 1, 1, ""))
    }

    @Test fun malformedDeviceInfoCannotOverrunBuffer() {
        assertThrows(IOException::class.java) { ByteArray(10).device() }
        assertThrows(IOException::class.java) { ByteArray(200) { -1 }.device() }
    }
}
