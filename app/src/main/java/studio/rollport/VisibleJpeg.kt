package studio.rollport

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/** One unfinished JPEG at most. This is deliberately scoped to the current camera session.
 * All operations run under the same lock as PTP requests, including promotion to the LRU. */
internal class VisibleJpeg(private val directory: File) {
    private var owner: Photo? = null
    private var file: File? = null
    private var bytes = 0L

    fun clear() {
        file?.delete()
        file = null
        owner = null
        bytes = 0L
    }

    fun length(photo: Photo): Long {
        if (photo != owner) return 0L
        if (file?.length() != bytes) clear()
        return bytes
    }

    /** One bounded transaction. Release the camera between calls for taps or a new selection. */
    fun advance(
        photo: Photo, read: (Long, Int) -> ByteArray?, retain: (Photo, File) -> Boolean
    ): Boolean {
        if (photo.raw || photo.size !in 1L..MAX_SIZE) return false
        if (photo != owner) clear()
        val offset = length(photo)
        val request = minOf(photo.size - offset, STEP).toInt()
        val next = read(offset, request) ?: return false
        if (next.size !in 1..request) return false
        val target = file ?: File.createTempFile("view", ".jpg", directory).also {
            file = it
            owner = photo
        }
        FileOutputStream(target, true).use { it.write(next) }
        bytes += next.size
        if (bytes == photo.size) {
            if (retain(photo, target)) file = null
            clear()
            return false
        }
        return true
    }

    fun appendTo(photo: Photo, output: OutputStream, progress: (Long) -> Unit): Long {
        val count = length(photo)
        if (count == 0L) return 0L
        file!!.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            var offset = 0L
            while (offset < count) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), count - offset).toInt())
                requireTransfer(read > 0, "预读文件不完整")
                output.write(buffer, 0, read)
                offset += read
                progress(offset)
            }
        }
        return count
    }

    companion object {
        const val MAX_SIZE = 32L shl 20
        const val STEP = 512L shl 10
    }
}
