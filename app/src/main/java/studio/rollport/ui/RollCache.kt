package studio.rollport.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Stable
import studio.rollport.Photo
import studio.rollport.Preview
import studio.rollport.Shot

/**
 * 按 session + photoId 隔离的内存缓存，防止跨会话串图或列表滚动闪烁。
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
        return thumbs.get(shot.cover)?.takeIf { dense || !it.dense }?.bitmap
    }

    @Synchronized
    fun putThumb(session: Int, shot: Shot, bitmap: Bitmap, dense: Boolean = false) {
        if (activeSession != session) return
        if (dense && thumbs.get(shot.cover)?.dense == false) return
        thumbs.put(shot.cover, Thumb(bitmap, dense))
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
