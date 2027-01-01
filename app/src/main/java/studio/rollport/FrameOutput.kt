package studio.rollport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Reads only the item the user explicitly chose in Android's photo picker. */
internal suspend fun pickedPreview(context: Context, uri: Uri): Preview = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val metadata = runCatching { resolver.openInputStream(uri)?.use { ExifInterface(it) } }.getOrNull()
    val orientation = metadata?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) ?: 1
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    val edge = maxOf(opts.outWidth, opts.outHeight)
    requireTransfer(edge in 1..65536, "无法读取照片")
    opts.inJustDecodeBounds = false
    opts.inSampleSize = sampleSize(edge, 1900)
    val image = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: throw IOException("无法解码照片")
    Preview(Photos.rotate(image, orientation), captureInfo(metadata), false)
}

internal fun pickedPixels(context: Context, uri: Uri): FramePixels {
    val resolver = context.contentResolver
    val orientation = runCatching {
        resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrNull() ?: 1
    return decodeFrame(orientation) { options ->
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}

internal suspend fun exportPicked(context: Context, uri: Uri, spec: FrameSpec, info: CaptureInfo) {
    withContext(Dispatchers.IO) {
        val pixels = pickedPixels(context, uri)
        val name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT))
        writeFrame(context, pixels, name, spec, info, null)
    }
}

/** Takes ownership of the full-size input. The source photo and unedited download stay untouched. */
internal suspend fun writeFrame(
    context: Context, pixels: FramePixels, stem: String, spec: FrameSpec, info: CaptureInfo, shot: Shot?,
    destination: PhotoStore = PhotoStore(context), beforePublish: suspend () -> Unit = {}
) {
    renderFrame(context, pixels, spec, info, shot) { rendered ->
        val owner = currentCoroutineContext()
        destination.saveCopy(stem, info.taken ?: shot?.captured, beforePublish) { out ->
            requireTransfer(rendered.compress(Bitmap.CompressFormat.JPEG, 96, out), "无法编码 JPG")
            owner.ensureActive()
        }
    }
}

internal suspend fun renderFrame(
    context: Context, pixels: FramePixels, spec: FrameSpec, info: CaptureInfo, shot: Shot?,
    consume: suspend (Bitmap) -> Unit
) {
    val owner = currentCoroutineContext()
    val rendered = try {
        owner.ensureActive()
        FrameRenderer(context).render(pixels, spec, spec.imprint(info, shot), outputBudget)
    } finally {
        pixels.bitmap.recycle()
    }
    try {
        owner.ensureActive()
        consume(rendered)
    } finally {
        rendered.recycle()
    }
}
