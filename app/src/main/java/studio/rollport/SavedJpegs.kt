package studio.rollport

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/** In-memory proof of the exact JPEG sent by this camera session, never a file-name match. */
internal class SavedJpegs {
    private val hashes = object : LinkedHashMap<Photo, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Photo, ByteArray>?) = size > 512
    }

    fun clear() = hashes.clear()

    fun remember(photo: Photo, destination: OutputStream, write: (OutputStream) -> Unit) {
        if (photo.raw || photo.size !in 1L..(96L shl 20)) return write(destination)
        val digest = MessageDigest.getInstance("SHA-256")
        write(DigestOutputStream(destination, digest))
        hashes[photo] = digest.digest()
    }

    /** Copy at most the announced length to a private staging file. A missing,
     * edited or inaccessible local copy must fall back to the camera. */
    fun restore(photo: Photo, target: File, open: () -> InputStream?, checkActive: () -> Unit): Boolean {
        val expected = hashes[photo] ?: return false
        try {
            checkActive()
            val digest = MessageDigest.getInstance("SHA-256")
            val source = open() ?: return false
            source.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var left = photo.size
                    while (left > 0) {
                        checkActive()
                        val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                        if (count <= 0) return false
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        left -= count
                    }
                    if (input.read() != -1) return false
                }
            }
            return MessageDigest.isEqual(expected, digest.digest())
        } catch (_: IOException) {
            return false
        } catch (_: SecurityException) {
            return false
        }
    }
}
