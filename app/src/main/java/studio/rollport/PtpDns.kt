package studio.rollport

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** RFC 6762 legacy unicast query. Some tethering interfaces aren't Android client Networks. */
internal object PtpDns {
    private const val type = "_ptp._tcp.local"
    private val nikon = Regex("""(?i)nikon|^(?:n?z[ _-]*[0-9]|z[ _-]*f\b)""")
    fun camera(name: String) = nikon.containsMatchIn(name)

    fun query(id: Int): ByteArray = ByteArrayOutputStream().apply {
        write(ByteBuffer.allocate(12).putShort(id.toShort()).putShort(0).putShort(1).array())
        for (part in type.split('.')) {
            write(part.length)
            write(part.toByteArray(Charsets.US_ASCII))
        }
        write(byteArrayOf(0, 0, 12, 0, 1)) // PTR IN
    }.toByteArray()

    // Only the sender of a matching on-link advertisement may be contacted. Never follow an
    // IP supplied by an unrelated additional record, and never use a custom port.
    fun advertisesNikon(bytes: ByteArray, length: Int, id: Int): Boolean = runCatching {
        val packet = ByteBuffer.wrap(bytes, 0, length)
        val answer = packet.u16()
        if (answer != 0 && answer != id || packet.u16() and 0xfa0f != 0x8000) return false
        val questions = packet.u16()
        val records = packet.u16() + packet.u16() + packet.u16()
        if (questions > 12 || records !in 1..128) return false
        fun name(): String {
            var resume = -1
            val labels = StringBuilder()
            repeat(64) {
                val count = packet.get().toInt() and 255
                if (count == 0) {
                    if (resume >= 0) packet.position(resume)
                    return labels.toString()
                }
                if (count and 0xc0 == 0xc0) {
                    val ptr = ((count and 63) shl 8) or (packet.get().toInt() and 255)
                    require(ptr in 12 until packet.position() - 2)
                    if (resume == -1) resume = packet.position()
                    packet.position(ptr)
                } else {
                    require(count <= 63 && labels.length + count < 255)
                    val label = ByteArray(count)
                    packet.get(label)
                    if (labels.isNotEmpty()) labels.append('.')
                    labels.append(String(label, Charsets.UTF_8))
                }
            }
            error("DNS name is too long")
        }
        repeat(questions) { name(); packet.int }
        var ptr = false
        var service: Boolean? = null
        repeat(records) {
            val owner = name()
            val kind = packet.u16()
            val klass = packet.u16() and 0x7fff
            val ttl = packet.int
            val size = packet.u16()
            val end = packet.position() + size
            require(end <= length)
            if (klass == 1 && ttl != 0) {
                fun match(value: String) = value.endsWith(".$type", true) && camera(value.dropLast(type.length + 1))
                if (kind == 12 && owner.equals(type, true)) {
                    val instance = name()
                    require(packet.position() == end)
                    if (match(instance)) ptr = true
                } else if (kind == 33 && match(owner) && size >= 7) {
                    packet.int
                    val port = packet.u16()
                    name()
                    require(packet.position() == end)
                    service = port == PtpIp.PORT
                }
            }
            packet.position(end)
        }
        service ?: ptr
    }.getOrDefault(false)
}
