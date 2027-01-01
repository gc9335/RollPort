package studio.rollport

import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

/** Only one transaction may use a PTP session at a time. */
internal interface Camera : Closeable {
    val model: String
    val identity: String
    fun handles(): IntArray
    /** Change notifications are hints. Only a fresh listing can authorize a new handle. */
    val mediaRevision: Long get() = 0L
    fun liveHandles(): IntArray = handles()
    fun info(handle: Int): Photo?
    fun thumbnail(handle: Int, dense: Boolean = false): ByteArray?
    /** A cache hit can only be improved if this transport offers a separate high-resolution preview. */
    val canUpgradeThumbnail: Boolean get() = false
    fun visibleThumbnail(photo: Photo, dense: Boolean): ByteArray? = thumbnail(photo.id.toInt(), dense)
    fun largeThumbnail(handle: Int): ByteArray? = null
    /** A direction already extracted from the file's header, never a new camera transaction. */
    fun knownOrientation(handle: Int): Int? = null
    fun part(handle: Int, offset: Long, size: Int): ByteArray? = null
    fun copy(photo: Photo, output: OutputStream, progress: (Long) -> Unit)
}

/** Only the IFD0 prefix is needed. Do not fetch a second image for a JPG + NEF pair. */
internal fun Camera.readOrientation(photo: Photo): Int? {
    val handle = photo.id.toInt()
    knownOrientation(handle)?.let { return it }
    val prefix = try {
        part(handle, 0, minOf(photo.size, 4096L).toInt())
    } catch (_: CameraResponse) {
        null // Some cameras offer thumbnails, but refuse partial object reads.
    }
    return prefix?.let(::sourceOrientation)
}

internal fun makePhoto(
    handle: Int, name: String, size: Long, width: Int, height: Int, taken: String,
    storageId: Int = 0, parentId: Int = 0
): Photo? {
    val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (extension !in listOf("jpg", "jpeg", "nef", "nrw") || size !in 1..0xfffffffeL) return null
    if (name.length > 230 || name.any { it == '/' || it == '\\' || it < ' ' } || name.startsWith('.')) return null
    return Photo(handle.toLong() and 0xffffffffL, name, size, width.coerceAtLeast(0),
        height.coerceAtLeast(0), taken.take(15), extension == "nef" || extension == "nrw", storageId, parentId)
}

internal class CameraResponse(val code: Int, val operation: Int) :
    IOException("相机返回 0x${code.toString(16)} · 指令 0x${operation.toString(16)}")

internal fun requireTransfer(valid: Boolean, reason: String = "相机数据格式不正确") {
    if (!valid) throw IOException(reason)
}

internal fun parseAddress(value: String): ByteArray {
    val octets = value.trim().split('.')
    requireTransfer(octets.size == 4 && octets.all {
        it.length in 1..3 && it.all { ch -> ch in '0'..'9' } && it.toInt() in 0..255
    }, "请输入相机的 IPv4 地址")
    val a = octets.map { it.toInt() }
    requireTransfer(a[0] == 10 || a[0] == 172 && a[1] in 16..31 ||
        a[0] == 192 && a[1] == 168 || a[0] == 169 && a[1] == 254, "请使用相机的局域网地址")
    return ByteArray(4) { a[it].toByte() }
}
