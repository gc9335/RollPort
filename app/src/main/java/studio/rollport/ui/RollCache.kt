package studio.rollport.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Stable
import studio.rollport.Photo
import studio.rollport.Preview
import studio.rollport.Shot

/**
 * 按 session + Photo 文件身份隔离的内存缓存，防止跨会话或同会话刷新重用 id 时串图与闪烁。
 */
@Stable
internal class RollMediaCache {
    private var activeSession: Int = Int.MIN_VALUE

    private val budget = (Runtime.getRuntime().maxMemory() / 5).coerceIn(16L shl 20, 60L shl 20).toInt()
    private data class Thumb(val bitmap: Bitmap, val dense: Boolean)
    private val thumbs = object : LruCache<Photo, Thumb>(budget * 2 / 3) {
        override fun sizeOf(key: Photo, value: Thumb) = value.bitmap.allocationByteCount.coerceAtLeast(1)
    }
    private val previews = object : LruCache<Shot, Preview>(budget / 3) {
        override fun sizeOf(key: Shot, value: Preview) = value.bitmap?.allocationByteCount ?: 4096
    }

    @Synchronized
    fun syncSession(session: Int) {
        if (activeSession != session) {
            thumbs.evictAll()
            previews.evictAll()
            activeSession = session
        }
    }

    // A later NEF can enrich the viewer's Exif but never invalidates the JPEG tile.
    @Synchronized
    fun getThumb(session: Int, shot: Shot, dense: Boolean = false): Bitmap? {
        if (activeSession != session) return null
        val key = shot.cover
        val entry = thumbs.get(key) ?: return null
        if (entry.bitmap.isRecycled) {
            thumbs.remove(key)
            return null
        }
        return entry.takeIf { dense || !it.dense }?.bitmap
    }

    @Synchronized
    fun putThumb(session: Int, shot: Shot, bitmap: Bitmap, dense: Boolean = false) {
        if (activeSession != session || bitmap.isRecycled) return
        val key = shot.cover
        val existing = thumbs.get(key)
        if (existing != null && !existing.bitmap.isRecycled) {
            if (dense && !existing.dense) return
            if (dense == existing.dense && existing.bitmap === bitmap) return
        }
        thumbs.put(key, Thumb(bitmap, dense))
    }

    @Synchronized
    fun getPreview(session: Int, shot: Shot): Preview? {
        if (activeSession != session) return null
        return previews.get(shot)
    }

    @Synchronized
    fun putPreview(session: Int, shot: Shot, preview: Preview) {
        if (activeSession != session) return
        previews.put(shot, preview)
    }
}
