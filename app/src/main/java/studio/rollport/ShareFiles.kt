package studio.rollport

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

/** A single, private, read-only handoff. Only the URIs in the chooser receive a grant. */
internal class ShareFiles(private val context: Context) {
    private val directory = File(context.cacheDir, "share/" + UUID.randomUUID())
    private val photos = arrayListOf<File>()

    fun next(stem: String, framed: Boolean): File {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建分享缓存")
        val clean = shareStem(stem) + if (framed) "_RollPort" else ""
        var file = File(directory, "$clean.jpg")
        var n = 2
        while (file.exists()) file = File(directory, "$clean (${n++}).jpg")
        photos += file
        return file
    }

    fun addOriginal(source: File, target: File, expectedSize: Long) {
        // Both paths are private app cache files. Hard links keep the shared URI valid
        // after LRU eviction, with no second copy. Fall back on other file systems.
        try {
            java.nio.file.Files.createLink(target.toPath(), source.toPath())
        } catch (_: IOException) {
            source.copyTo(target)
        } catch (_: UnsupportedOperationException) {
            source.copyTo(target)
        }
        requireTransfer(target.length() == expectedSize, "分享文件长度校验失败")
    }

    fun cancel() {
        photos.forEach { it.delete() }
        directory.delete()
    }

    fun chooser(): Intent {
        val uris = photos.mapTo(ArrayList<Uri>()) { photo ->
            requireTransfer(photo.length() > 0L, "待分享的照片不完整")
            FileProvider.getUriForFile(context, context.packageName + ".share", photo)
        }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        send.type = "image/jpeg"
        send.clipData = ClipData("归片", arrayOf("image/jpeg"), ClipData.Item(uris.first())).apply {
            for (i in 1 until uris.size) addItem(ClipData.Item(uris[i]))
        }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    companion object {
        // A receiving app may open a stream after returning to the gallery.
        // Prune only our completed/abandoned handoffs at startup or the next share.
        fun prune(cache: File, now: Long = System.currentTimeMillis()) {
            val limit = now - 24L * 60 * 60 * 1000
            File(cache, "share").listFiles()?.forEach { group ->
                if (!group.isDirectory || group.lastModified() >= limit) return@forEach
                group.listFiles()?.filter { it.isFile && it.extension == "jpg" }?.forEach { it.delete() }
                group.delete()
            }
        }
    }
}

internal fun shareStem(name: String): String =
    name.filter { it.isLetterOrDigit() || it in "_- " }.trim().take(64).ifBlank { "RollPort" }
