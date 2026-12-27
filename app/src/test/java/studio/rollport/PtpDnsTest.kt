package studio.rollport

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class PtpDnsTest {
    private val id = 0x9876
    private fun response(instance: String, port: Int, ttl: Int = 120): ByteArray {
        val packet = ByteBuffer.allocate(512).put(PtpDns.query(id))
        packet.putShort(2, 0x8400.toShort()).putShort(6, 1).putShort(10, 1)
        val name = instance.toByteArray()
        packet.putShort(0xc00c.toShort()).putShort(12).putShort(1).putInt(ttl).putShort((name.size + 3).toShort())
        val pointer = 0xc000 or packet.position()
        packet.put(name.size.toByte()).put(name).putShort(0xc00c.toShort())
        packet.putShort(pointer.toShort()).putShort(33).putShort(0x8001.toShort()).putInt(ttl)
        packet.putShort(8).putInt(0).putShort(port.toShort()).putShort(0xc00c.toShort())
        return packet.array().copyOf(packet.position())
    }

    @Test fun checksServiceBrandAndAdvertisedPort() {
        fun accepts(b: ByteArray) = PtpDns.advertisesNikon(b, b.size, id)
        assertTrue(accepts(response("Nikon Z 30", 15740)))
        assertTrue(accepts(response("Z_30_abc", 15740)))
        assertFalse(accepts(response("Z_30_abc", 5000)))
        assertFalse(accepts(response("Z_30_abc", 15740, 0)))
        assertFalse(accepts(response("Other camera", 15740)))
        assertFalse(accepts(PtpDns.query(id)))
        assertFalse(accepts(response("Z 30", 15740).also { it[0] = 1 }))
    }

    @Test fun rejectsTruncatedOrCyclicDnsNames() {
        val packet = response("NIKON", 15740)
        for (i in packet.indices) assertFalse(PtpDns.advertisesNikon(packet, i, id))
        packet[12] = 0xc0.toByte()
        packet[13] = 12
        assertFalse(PtpDns.advertisesNikon(packet, packet.size, id))
    }
}
