package studio.rollport

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** JPEGInterchangeFormat and JPEGInterchangeFormatLength from the NEF's TIFF SubIFDs. */
internal data class NefPreview(val offset: Long, val length: Int, val orientation: Int)

/** Some Z 30 SubIFDs start inside the prefix already fetched to read their offsets. */
internal fun NefPreview.readJpeg(header: ByteArray, read: (Long, Int) -> ByteArray?): ByteArray? {
    val cached = (header.size - offset).coerceIn(0, length.toLong()).toInt()
    if (cached == 0) return read(offset, length)?.takeIf { it.size == length }
    if (cached == length) return header.copyOfRange(offset.toInt(), offset.toInt() + length)
    val tail = read(offset + cached, length - cached) ?: return null
    if (tail.size != length - cached) return null
    return ByteArray(length).also {
        header.copyInto(it, 0, offset.toInt(), offset.toInt() + cached)
        tail.copyInto(it, cached)
    }
}

private fun tiff(header: ByteArray): ByteBuffer? {
    if (header.size < 8) return null
    val b = ByteBuffer.wrap(header)
    b.order(when (b.short.toInt()) {
        0x4949 -> ByteOrder.LITTLE_ENDIAN
        0x4d4d -> ByteOrder.BIG_ENDIAN
        else -> return null
    })
    if (b.u16() != 42) return null
    return b
}

private fun ByteBuffer.entries(offset: Int): IntProgression {
    if (offset !in 8..limit() - 2) return IntRange.EMPTY
    val count = getShort(offset).toInt() and 0xffff
    if (offset + 2 + count * 12 > limit()) return IntRange.EMPTY
    return offset + 2 until offset + 2 + count * 12 step 12
}

private fun ByteBuffer.orientation(): Int? {
    for (entry in entries(getInt(4))) {
        if (getShort(entry).toInt() == 274 && getShort(entry + 2).toInt() == 3 && getInt(entry + 4) == 1) {
            return getShort(entry + 8).toInt().takeIf { it in 1..8 }
        }
    }
    return null
}

/** An absent tag on an unadorned PTP thumbnail is not proof of a horizontal capture. */
internal fun sourceOrientation(header: ByteArray): Int? {
    val directory = if (header.firstOrNull() == 0xff.toByte()) jpegTiff(header) else header
    return tiff(directory)?.orientation()
}

internal fun nefOrientation(header: ByteArray) = sourceOrientation(header) ?: 1

/** Nikon can send either an unrotated JPEG preview or pixels already rotated in-camera. */
internal fun previewOrientation(width: Int, height: Int, tagged: Int?, original: Int?): Int {
    val angle = tagged?.takeIf { it in 2..8 } ?: original?.takeIf { it in 2..8 } ?: 1
    return if (angle in 5..8 && height > width) 1 else angle
}

/** JPEG APP1 uses the second TIFF directory for its small JPEG. Offsets are TIFF-relative. */
internal fun embeddedThumb(tiffBytes: ByteArray): ByteArray? {
    val b = tiff(tiffBytes) ?: return null
    val root = b.getInt(4)
    if (root !in 8..b.limit() - 6) return null
    val next = root + 2 + 12 * (b.getShort(root).toInt() and 0xffff)
    if (next > b.limit() - 4) return null
    var start = 0
    var size = 0
    for (p in b.entries(b.getInt(next))) {
        if (b.getInt(p + 4) != 1) continue
        val value = when (b.getShort(p + 2).toInt()) {
            3 -> b.getShort(p + 8).toInt() and 0xffff
            4 -> b.getInt(p + 8)
            else -> continue
        }
        when (b.getShort(p).toInt()) {
            513 -> start = value
            514 -> size = value
        }
    }
    if (size !in 4..512 * 1024 || start !in 8..b.limit() - size ||
        b.get(start) != 0xff.toByte() || b.get(start + 1) != 0xd8.toByte()) return null
    return tiffBytes.copyOfRange(start, start + size)
}

/** Read the TIFF and Exif directories directly. A prefix need not contain the thumbnail
 * pixel data or the Nikon MakerNote, which a general RAW decoder may try to seek to. */
internal fun nefInfo(prefix: ByteArray): CaptureInfo {
    val b = tiff(prefix) ?: return CaptureInfo()
    fun directory(offset: Int) = b.entries(offset).associateBy { b.getShort(it).toInt() and 0xffff }
    fun ascii(entry: Int?): String {
        if (entry == null || b.getShort(entry + 2).toInt() != 2) return ""
        val length = b.getInt(entry + 4)
        if (length !in 1..256) return ""
        val start = if (length <= 4) entry + 8 else b.getInt(entry + 8)
        if (start !in 0..prefix.size - length) return ""
        return String(prefix, start, length, Charsets.US_ASCII).substringBefore('\u0000')
            .filterNot { it.isISOControl() }.trim().take(96)
    }
    fun integer(entry: Int?): Int? {
        if (entry == null || b.getInt(entry + 4) != 1) return null
        return when (b.getShort(entry + 2).toInt()) {
            3 -> b.getShort(entry + 8).toInt() and 0xffff
            4 -> b.getInt(entry + 8)
            else -> null
        }?.takeIf { it > 0 }
    }
    fun ratio(entry: Int?): Double? {
        if (entry == null || b.getShort(entry + 2).toInt() != 5 || b.getInt(entry + 4) != 1) return null
        val start = b.getInt(entry + 8)
        if (start !in 8..prefix.size - 8) return null
        val n = b.getInt(start).toLong() and 0xffffffffL
        val d = b.getInt(start + 4).toLong() and 0xffffffffL
        return if (n == 0L || d == 0L) null else n.toDouble() / d
    }
    val root = directory(b.getInt(4))
    val tags = directory(integer(root[34665]) ?: 0)
    return CaptureInfo(
        camera = ascii(root[272]), lens = ascii(tags[42036]),
        focal = ratio(tags[37386])?.let { photoNumber(it) + "mm" }.orEmpty(),
        aperture = ratio(tags[33437])?.let { "f/" + photoNumber(it) }.orEmpty(),
        shutter = ratio(tags[33434])?.let(::exposureLabel).orEmpty(),
        iso = integer(tags[34855])?.let { "ISO $it" }.orEmpty(),
        taken = exifDate(ascii(tags[36867])) ?: exifDate(ascii(tags[36868])) ?: exifDate(ascii(root[306]))
    )
}

internal fun nefPreview(header: ByteArray, fileSize: Long, forExport: Boolean = false): NefPreview? {
    val b = tiff(header) ?: return null
    val orientation = b.orientation() ?: 1
    val offsets = mutableListOf<Int>()
    for (entry in b.entries(b.getInt(4))) {
        if (b.getShort(entry).toInt() != 330 || b.getShort(entry + 2).toInt() != 4) continue
        val count = b.getInt(entry + 4)
        val start = if (count == 1) entry + 8 else b.getInt(entry + 8)
        if (count !in 1..32 || start !in 0..header.size - 4 * count) continue
        repeat(count) { offsets.add(b.getInt(start + 4 * it)) }
    }
    val limit = if (forExport) 32 * 1024 * 1024 else 8 * 1024 * 1024
    val candidates = offsets.mapNotNull { pos ->
        var offset = 0L
        var length = 0
        for (entry in b.entries(pos)) {
            if (b.getInt(entry + 4) != 1 || b.getShort(entry + 2).toInt() != 4) continue
            when (b.getShort(entry).toInt()) {
                513 -> offset = b.getInt(entry + 8).toLong() and 0xffffffffL
                514 -> length = b.getInt(entry + 8)
            }
        }
        if (length in 16384..limit && offset > 0 && offset + length <= fileSize) {
            NefPreview(offset, length, orientation)
        } else null
    }
    // Z 30 files usually carry both a screen-size JPEG and a full-resolution one.
    return if (forExport) candidates.maxByOrNull { it.length } else candidates.minByOrNull { it.length }
}
