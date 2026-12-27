package studio.rollport

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal fun le(size: Int): ByteBuffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
internal fun ByteArray.little(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
internal fun ByteBuffer.u32(): Long = int.toLong() and 0xffffffffL
internal fun ByteBuffer.u16(): Int = short.toInt() and 0xffff

// PTP strings count UTF-16 code units, including the trailing NUL.
private fun ByteBuffer.ptpString(): String {
    requireTransfer(hasRemaining())
    val count = get().toInt() and 0xff
    if (count == 0) return ""
    requireTransfer(remaining() >= count * 2)
    val bytes = ByteArray(count * 2)
    get(bytes)
    return String(bytes, Charsets.UTF_16LE).trimEnd('\u0000')
}

internal fun ByteArray.ids(): IntArray = little().run {
    requireTransfer(remaining() >= 4)
    val count = int
    requireTransfer(count in 0..1_000_000 && count * 4 == remaining())
    IntArray(count) { int }
}

internal data class PtpDevice(val model: String, val serial: String, val operations: Set<Int>)

internal fun ByteArray.device(): PtpDevice = little().run {
    requireTransfer(remaining() >= 9)
    position(8)
    ptpString()
    requireTransfer(remaining() >= 2)
    short // functional mode
    val operations = mutableSetOf<Int>()
    repeat(5) { group ->
        requireTransfer(remaining() >= 4)
        val count = int
        requireTransfer(count in 0..remaining() / 2)
        if (group == 0) repeat(count) { operations.add(u16()) } else position(position() + count * 2)
    }
    val make = ptpString()
    val model = ptpString()
    ptpString() // firmware
    val serial = if (hasRemaining()) ptpString() else ""
    requireTransfer(make.contains("Nikon", true) || model.contains("Nikon", true), "此设备并非尼康相机")
    PtpDevice(model.ifBlank { make }, serial, operations)
}

internal fun ByteArray.photo(handle: Int): Photo? = little().run {
    requireTransfer(remaining() >= 53)
    val storage = int
    if (u16() == 0x3001) return null // Association (folder)
    position(8)
    val size = u32()
    position(26)
    val width = int
    val height = int
    val parent = getInt(38)
    position(52)
    val name = ptpString()
    val date = if (hasRemaining()) ptpString() else ""
    makePhoto(handle, name, size, width, height, date, storage, parent)
}
