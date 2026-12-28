package studio.rollport

import java.time.Duration
import java.time.format.DateTimeFormatter
import java.util.Locale

private val staTime = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT)

/** GetObjectSize is a Nikon data-in operation. Only accept a complete, positive size. */
internal fun ByteArray.nikonSize(): Long {
    val value = when (size) {
        8 -> little().long
        4 -> little().u32()
        else -> -1L
    }
    requireTransfer(value >= 0, "相机返回的文件长度无效")
    return value
}

/** PC mode can supply a header but no PTP ObjectInfo. Never infer JPEG/RAW from a suffix alone. */
internal fun staPhoto(handle: Int, storage: Int, size: Long, header: ByteArray, previous: Photo?): Photo? {
    val jpeg = header.size >= 4 && header[0] == 0xff.toByte() && header[1] == 0xd8.toByte() &&
        header[2] == 0xff.toByte()
    val raw = header.size >= 8 && (header[0] == 0x49.toByte() && header[1] == 0x49.toByte() &&
        header[2] == 42.toByte() && header[3] == 0.toByte() ||
        header[0] == 0x4d.toByte() && header[1] == 0x4d.toByte() &&
        header[2] == 0.toByte() && header[3] == 42.toByte())
    if (!jpeg && !raw) return null
    // Both NEF and JPEG APP1 contain a TIFF directory. A full JPEG is never needed to read the clock.
    val tiff = if (raw) header else jpegTiff(header)
    val taken = nefInfo(tiff).taken?.format(staTime).orEmpty()
    val prefix = handle ushr 24
    val stem = if (prefix == 0x09 || prefix == 0x29) handle and 0xffffff else handle
    val suffix = if (raw) "NEF" else "JPG"
    val name = "Z_" + stem.toUInt().toString(16).uppercase(Locale.ROOT).padStart(6, '0') + "." + suffix
    val photo = makePhoto(handle, name, size, 0, 0, taken, storage) ?: return null
    return if (previous != null && photo.sameStaObject(previous)) previous else photo
}

/** A FAT card can round the PTP capture time to the next even second. */
internal fun Photo.sameStaObject(known: Photo): Boolean {
    if (id != known.id || storageId != known.storageId || raw != known.raw || size != known.size) return false
    if (taken == known.taken && taken.isNotEmpty()) return true
    val a = captureTime(taken) ?: return false
    val b = captureTime(known.taken) ?: return false
    return Duration.between(a, b).abs().seconds <= 2
}

/** Older PC-mode catalogues sometimes stored only the JPEG's clock. Preserve the
 * old cache key only when the live NEF independently confirms the same exposure. */
internal fun Photo.restoreUndatedStaRaw(known: Photo?, mate: Photo?): Photo {
    if (known == null || !known.raw || !known.staAlias || known.taken.isNotEmpty() ||
        mate == null || !isStaNegativeOf(mate) || taken.isEmpty()) return this
    return if (copy(taken = "") == known && sameStaObject(known.copy(taken = mate.taken))) known else this
}

private fun Photo.isStaNegativeOf(jpeg: Photo) = raw && !jpeg.raw && storageId == jpeg.storageId &&
    (id ushr 24 == 0x09L || id ushr 24 == 0x29L) && jpeg.id == (id xor 0x20000000L)

internal data class StaPairPreview(val bytes: ByteArray, val orientation: Int, val info: CaptureInfo)

/** Detail view only. PC mode may deny GetLargeThumb, but the paired NEF often holds
 * a screen-size JPEG. Check its actual size and clock before using any pixels. */
internal fun readStaPairPreview(
    shot: Shot, size: () -> Long, read: (Long, Int) -> ByteArray?
): StaPairPreview? {
    val raw = shot.companionRaw ?: return null
    val jpeg = shot.cover
    if (!raw.isStaNegativeOf(jpeg) || jpeg.size <= 2L * 1024 * 1024 || raw.size <= 384L * 1024) return null
    val clock = captureTime(jpeg.taken) ?: return null
    if (size() != raw.size) return null
    val header = read(0, 384 * 1024)?.takeIf { it.size == 384 * 1024 } ?: return null
    val info = nefInfo(header)
    val taken = info.taken ?: return null
    if (Duration.between(clock, taken).abs().seconds > 2) return null
    if (raw.taken.isNotEmpty()) {
        val expected = captureTime(raw.taken) ?: return null
        if (Duration.between(expected, taken).abs().seconds > 2) return null
    }
    val image = nefPreview(header, raw.size) ?: return null
    if (image.length > 3 * 1024 * 1024 || image.length + header.size >= jpeg.size) return null
    val bytes = image.readJpeg(header, read) ?: return null
    if (bytes[0] != 0xff.toByte() || bytes[1] != 0xd8.toByte() ||
        bytes[bytes.lastIndex - 1] != 0xff.toByte() || bytes.last() != 0xd9.toByte()) return null
    return StaPairPreview(bytes, image.orientation, info)
}

/** Recover the native catalogue entry from the private thumbnail index after changing routes. */
internal fun nativePreviewKey(key: String): Photo? {
    val fields = key.split('|')
    if (fields.size != 8) return null
    val id = fields[2].toLongOrNull()?.takeIf { it in 1..0xffffffffL } ?: return null
    val photo = makePhoto(id.toInt(), fields[3], fields[4].toLongOrNull() ?: return null,
        fields[6].toIntOrNull() ?: return null, fields[7].toIntOrNull() ?: return null, fields[5],
        fields[0].toIntOrNull() ?: return null, fields[1].toIntOrNull() ?: return null)
    return photo?.takeIf { !it.staAlias && it.cacheKey() == key }
}

internal val Photo.staAlias get() = parentId == 0 && name.startsWith("Z_") && width == 0 && height == 0

/** Reuse the prefix for a visible, small JPEG without an EXIF thumbnail. Never fetch a RAW
 * companion or queue a long original transfer just to paint a cell. A size of zero is prefetch. */
internal fun completeSmallJpeg(
    header: ByteArray, visibleSize: Long, read: (Long, Int) -> ByteArray?
): ByteArray? {
    if (header.size < 4 || header[0] != 0xff.toByte() || header[1] != 0xd8.toByte()) return null
    val image = when {
        visibleSize == 0L || visibleSize == header.size.toLong() -> header
        visibleSize <= header.size || visibleSize > 2L * 1024 * 1024 -> return null
        else -> {
            val remaining = visibleSize.toInt() - header.size
            val tail = read(header.size.toLong(), remaining) ?: return null
            if (tail.size != remaining) return null
            header + tail
        }
    }
    return image.takeIf { it[it.lastIndex - 1] == 0xff.toByte() && it.last() == 0xd9.toByte() }
}

internal val LARGE_GRID_JPEG = (2L * 1024 * 1024 + 1)..(32L * 1024 * 1024)

/** The slow path is only for a settled, visible JPEG whose embedded preview is absent.
 * Release the camera between reads so a save or newly visible tile can take priority. */
internal suspend fun readMissingPreview(
    photo: Photo,
    prefix: ByteArray,
    output: java.io.OutputStream,
    read: suspend (Long, Int) -> ByteArray?
): Boolean {
    if (photo.raw || photo.size !in LARGE_GRID_JPEG || prefix.size !in 4..(96 * 1024) ||
        prefix[0] != 0xff.toByte() || prefix[1] != 0xd8.toByte()) return false
    output.write(prefix)
    var offset = prefix.size.toLong()
    while (offset < photo.size) {
        val size = minOf(1024 * 1024L, photo.size - offset).toInt()
        val chunk = read(offset, size) ?: return false
        if (chunk.size != size) return false
        output.write(chunk)
        offset += size
    }
    return true
}

/** The APP1 length is available even when the catalogue only read the first 4 KiB. */
internal fun jpegTiffRange(header: ByteArray): IntRange? {
    fun byte(at: Int) = header[at].toInt() and 255
    if (header.size < 4 || byte(0) != 0xff || byte(1) != 0xd8) return null
    var i = 2
    while (i < header.size && byte(i) == 0xff) {
        while (i < header.size && byte(i) == 0xff) i++
        if (i >= header.size - 2) break
        when (val marker = byte(i++)) {
            0, 0xd9, 0xda -> break
            1, in 0xd0..0xd7 -> continue
            else -> {
                val length = (byte(i) shl 8) or byte(i + 1)
                if (length < 2) break
                val end = i + minOf(length, header.size - i)
                if (marker == 0xe1 && end - i >= 8 &&
                    byte(i + 2) == 69 && byte(i + 3) == 120 && byte(i + 4) == 105 &&
                    byte(i + 5) == 102 && byte(i + 6) == 0 && byte(i + 7) == 0) {
                    if (length > Int.MAX_VALUE - i) return null
                    return i + 8 until i + length
                }
                i = end
            }
        }
    }
    return null
}

/** Read only the Exif APP1 payload. A partial file may end inside APP1, after the root IFD. */
internal fun jpegTiff(header: ByteArray): ByteArray {
    val range = jpegTiffRange(header) ?: return byteArrayOf()
    return header.copyOfRange(range.first, minOf(range.last + 1, header.size))
}
