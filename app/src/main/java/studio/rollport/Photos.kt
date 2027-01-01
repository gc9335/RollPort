package studio.rollport

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/** Private staging files owned by one camera session, accessed under its I/O lock. */
internal class StagedJpegs {
    private val recent = LinkedHashMap<Photo, File>(4, 0.75f, true)

    operator fun get(photo: Photo): File? {
        val file = recent[photo] ?: return null
        if (file.length() == photo.size) return file
        recent.remove(photo)
        file.delete()
        return null
    }

    // Keep at most three recent sources. A very large frame export can use its
    // own single file, as before, but cannot coexist with other staged files.
    fun retain(photo: Photo, file: File): Boolean {
        if (photo.raw || photo.size <= 0 || file.length() != photo.size) return false
        val old = recent.put(photo, file)
        if (old != null && old != file) old.delete()
        var bytes = recent.keys.sumOf { it.size }
        while (recent.size > 1 && (recent.size > 3 || bytes > (96L shl 20))) {
            val victim = recent.keys.first()
            bytes -= victim.size
            recent.remove(victim)?.delete()
        }
        return true
    }

    fun clear() {
        recent.values.forEach { it.delete() }
        recent.clear()
    }
}

/** Only a visible JPEG may stage an original. Background prefetch never does. */
internal class Photos(private val directory: File) {
    private val originals = StagedJpegs()
    private val partial = VisibleJpeg(directory)
    private val savedJpegs = SavedJpegs()
    private val angles = mutableMapOf<Photo, Int>()
    // Two decoded Z 30 previews can already exceed the viewer's bitmap budget on
    // lower-memory phones. Keep a few compressed renders for back-swipes in this session.
    private val staPreviews = object : LruCache<Shot, StaPairPreview>(4 * 1024 * 1024) {
        override fun sizeOf(key: Shot, value: StaPairPreview) = value.bytes.size
    }

    fun clear() {
        savedJpegs.clear()
        angles.clear()
        staPreviews.evictAll()
        partial.clear()
        originals.clear()
    }

    fun cachedBytes(camera: Camera, photo: Photo): Long = when {
        originals[photo] != null -> photo.size
        camera is PtpIp && camera.canReadRanges -> partial.length(photo)
        else -> 0L
    }

    fun prefetchBlock(camera: PtpIp, photo: Photo): Boolean {
        if (!camera.canReadRanges || originals[photo] != null) return false
        return partial.advance(photo, { start, size -> camera.part(photo.id.toInt(), start, size) },
            originals::retain)
    }

    private fun copySource(camera: Camera, photo: Photo, output: OutputStream, progress: (Long) -> Unit) {
        if (camera is PtpIp && camera.canReadRanges && !photo.raw) {
            val start = partial.appendTo(photo, output, progress)
            camera.copyFrom(photo, output, start, progress)
            if (start != 0L) partial.clear()
        } else camera.copy(photo, output, progress)
    }

    fun retainVisible(photo: Photo, file: File) = originals.retain(photo, file)

    private fun companionAngle(camera: Camera, shot: Shot) = shot.companionRaw?.let { raw ->
        angles[raw]?.takeIf { it in 1..8 } ?: camera.readOrientation(raw)
    }

    /** Called under the session's I/O lock. One lookup covers all preview sizes. */
    fun originalOrientation(camera: Camera, shot: Shot): Int? {
        return angles.getOrPut(shot.cover) {
            camera.readOrientation(shot.cover) ?: companionAngle(camera, shot) ?: 0
        }.takeIf { it in 1..8 }
    }

    fun writeOriginal(
        camera: Camera, photo: Photo, output: FileOutputStream, rememberJpeg: Boolean = false,
        progress: (Long) -> Unit
    ) {
        val cached = originals[photo]
        if (cached == null) {
            if (rememberJpeg && camera is PtpIp && !photo.raw) {
                savedJpegs.remember(photo, output) { copySource(camera, photo, it, progress) }
            } else copySource(camera, photo, output, progress)
            return
        }
        cached.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            var offset = 0L
            while (offset < photo.size) {
                val n = input.read(buffer)
                requireTransfer(n > 0, "预览缓存不完整")
                output.write(buffer, 0, n)
                offset += n
                progress(offset)
            }
        }
    }

    fun original(
        camera: Camera, photo: Photo, store: PhotoStore,
        progress: ((Long) -> Unit)? = null, checkActive: () -> Unit
    ): File {
        originals[photo]?.let { return it }
        val tmp = File.createTempFile("view", ".jpg", directory)
        var retained = false
        try {
            val local = savedJpegs.restore(photo, tmp, { store.openSavedJpeg(camera.identity, photo) }, checkActive)
            if (!local) {
                checkActive()
                tmp.outputStream().use { output ->
                    copySource(camera, photo, output) { received ->
                        checkActive()
                        progress?.invoke(received)
                    }
                }
            }
            checkActive()
            retained = originals.retain(photo, tmp)
            requireTransfer(retained, "未能完整读取原图")
            return tmp
        } finally {
            if (!retained) tmp.delete()
        }
    }

    private fun header(camera: Camera, file: Photo, size: Int): ByteArray? =
        camera.part(file.id.toInt(), 0, minOf(file.size, size.toLong()).toInt())

    private fun exif(bytes: ByteArray?) =
        bytes?.let { runCatching { ExifInterface(it.inputStream()) }.getOrNull() }

    private fun readInfo(camera: Camera, shot: Shot, main: ExifInterface?, reduced: Boolean): Pair<CaptureInfo, Int> {
        var info = captureInfo(main)
        // A Nikon large thumbnail is often a bare JPEG. Read the metadata, not the entire file.
        if (reduced && !info.complete) {
            val bytes = header(camera, shot.cover, if (shot.cover.raw) 64 * 1024 else 160 * 1024)
            bytes?.let(::sourceOrientation)?.let { angles[shot.cover] = it }
            if (bytes != null && shot.cover.raw) info = nefInfo(bytes).withFallback(info)
            val source = if (shot.cover.raw) null else exif(bytes)
            if (source != null) {
                info = captureInfo(source).withFallback(info)
            }
        }
        val negative = shot.companionRaw
        if (negative != null && (!info.complete || info.lens.isBlank())) {
            val prefix = header(camera, negative, 64 * 1024)
            if (prefix != null) {
                sourceOrientation(prefix)?.let { angles[negative] = it }
                val rawInfo = nefInfo(prefix)
                info = info.withFallback(rawInfo)
                if (!info.complete && negative.size > prefix.size) {
                    val tail = camera.part(negative.id.toInt(), prefix.size.toLong(),
                        minOf(320L * 1024, negative.size - prefix.size).toInt())
                    if (tail != null) info = info.withFallback(captureInfo(exif(prefix + tail)))
                }
            }
        }
        val orientation = main?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)?.takeIf { it in 1..8 }
            ?: 0
        if (!reduced && orientation != 0) angles[shot.cover] = orientation
        return info to orientation
    }

    fun preview(camera: Camera, shot: Shot, store: PhotoStore, checkActive: () -> Unit): Preview {
        val photo = shot.cover
        val handle = photo.id.toInt()
        if (photo.raw) {
            val prefix = header(camera, photo, 384 * 1024)
            val jpeg = prefix?.let { nefPreview(it, photo.size) }
            if (jpeg != null) {
                val bytes = jpeg.readJpeg(prefix) { start, length -> camera.part(handle, start, length) }
                val bitmap = bytes?.let { decode(it, 1800) }
                if (bitmap != null) {
                    val raw = nefInfo(prefix)
                    val info = if (raw.complete) raw else raw.withFallback(captureInfo(exif(prefix)))
                    val angle = previewOrientation(bitmap.width, bitmap.height, null, jpeg.orientation)
                    return Preview(rotate(bitmap, angle), info, true)
                }
            }
        }
        fun result(image: Bitmap?, main: ExifInterface?, reduced: Boolean): Preview {
            val (info, tagged) = readInfo(camera, shot, main, reduced)
            val bitmap = image ?: return Preview(null, info, reduced)
            val angle = when {
                !reduced -> tagged.takeIf { it != 0 } ?: companionAngle(camera, shot) ?: 1
                else -> {
                    val original = if (tagged <= 1 && bitmap.width >= bitmap.height)
                        originalOrientation(camera, shot) else null
                    previewOrientation(bitmap.width, bitmap.height, tagged, original)
                }
            }
            return Preview(rotate(bitmap, angle), info, reduced)
        }
        val large = try { camera.largeThumbnail(handle) } catch (_: CameraResponse) { null }
        if (large != null && large.isNotEmpty()) {
            decode(large, 2048)?.let { return result(it, exif(large), true) }
        }
        if (photo.raw || photo.size > 96L * 1024 * 1024) return result(null, null, true)
        val sta = (camera as? PtpIp)?.takeIf { it.usesNikonFiles }
        val raw = shot.companionRaw
        if (sta != null && raw != null && originals[photo] == null) {
            checkActive()
            val cached = staPreviews.get(shot)
            val embedded = cached ?: try { sta.pairedPreview(shot, checkActive) } catch (_: CameraResponse) { null }
            if (embedded != null) {
                checkActive()
                val bitmap = decode(embedded.bytes, 2048)
                if (bitmap != null && maxOf(bitmap.width, bitmap.height) >= 960) {
                    angles[raw] = embedded.orientation
                    var info = embedded.info
                    if (cached == null && (!info.complete || info.lens.isBlank())) {
                        checkActive()
                        val tags = try { header(camera, photo, 64 * 1024) } catch (_: CameraResponse) { null }
                        info = info.withFallback(captureInfo(exif(tags)))
                    }
                    if (cached == null) staPreviews.put(shot, embedded.copy(info = info))
                    val angle = previewOrientation(bitmap.width, bitmap.height, null, embedded.orientation)
                    return Preview(rotate(bitmap, angle), info, true)
                }
            }
        }
        checkActive()
        // Nikon partial reads have a clean cancellation boundary after each transaction.
        val file = original(camera, photo, store) { if (sta != null) checkActive() }
        val tags = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val bitmap = scaled(1800) { BitmapFactory.decodeFile(file.absolutePath, it) }
        return result(bitmap, tags, false)
    }

    /** A framed copy uses the camera JPEG, or the largest embedded render in a RAW-only shot. */
    fun forFrame(camera: Camera, shot: Shot, store: PhotoStore, checkActive: () -> Unit): FramePixels {
        val photo = shot.cover
        if (photo.raw) {
            val prefix = header(camera, photo, 384 * 1024)
            val jpeg = prefix?.let { nefPreview(it, photo.size, forExport = true) }
            if (jpeg != null) {
                val bytes = jpeg.readJpeg(prefix) { start, length -> camera.part(photo.id.toInt(), start, length) }
                if (bytes != null) return decodeFrame(jpeg.orientation) { opts ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                }.copy(info = nefInfo(prefix))
            }
            throw java.io.IOException("无法提取 NEF 内嵌图，请保存原片")
        }
        val file = original(camera, photo, store, checkActive = checkActive)
        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val angle = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)?.takeIf { it in 1..8 }
            ?: companionAngle(camera, shot) ?: 1
        val (info, _) = readInfo(camera, shot, exif, false)
        return decodeFrame(angle) { opts -> BitmapFactory.decodeFile(file.absolutePath, opts) }.copy(info = info)
    }

    companion object {
        fun rotate(photo: Bitmap, orientation: Int): Bitmap {
            if (orientation !in 2..8) return photo
            return Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, orientationMatrix(orientation), true)
        }

        fun decode(bytes: ByteArray, bound: Int = 360): Bitmap? =
            scaled(bound) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }

        fun decode(file: File, bound: Int): Bitmap? =
            scaled(bound) { BitmapFactory.decodeFile(file.absolutePath, it) }

        private fun scaled(bound: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            decode(opts)
            val longEdge = maxOf(opts.outHeight, opts.outWidth)
            if (longEdge <= 0 || longEdge > 65536) return null
            opts.inJustDecodeBounds = false
            opts.inSampleSize = sampleSize(longEdge, bound)
            return decode(opts)
        }
    }
}

internal fun sampleSize(longEdge: Int, bound: Int): Int {
    var factor = 1
    while (longEdge / factor > bound) factor *= 2
    return factor
}
