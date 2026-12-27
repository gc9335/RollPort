package studio.rollport

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.IOException

internal data class FramePixels(val bitmap: Bitmap, val orientation: Int = 1, val info: CaptureInfo = CaptureInfo()) {
    val width get() = if (orientation in 5..8) bitmap.height else bitmap.width
    val height get() = if (orientation in 5..8) bitmap.width else bitmap.height
}

internal fun orientationMatrix(orientation: Int) = Matrix().apply {
    when (orientation) {
        2 -> setScale(-1f, 1f)
        3 -> setRotate(180f)
        4 -> setScale(1f, -1f)
        5 -> { setRotate(90f); postScale(-1f, 1f) }
        6 -> setRotate(90f)
        7 -> { setRotate(90f); postScale(1f, -1f) }
        8 -> setRotate(-90f)
    }
}

// Peak use includes the source, the expanded canvas, the viewer cache and JPEG encoder.
internal val outputBudget get() = (Runtime.getRuntime().maxMemory() / 9)
    .coerceIn(5_500_000L, 33_000_000L)

internal fun decodeFrame(orientation: Int, decode: (BitmapFactory.Options) -> Bitmap?): FramePixels {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(opts)
    val width = opts.outWidth
    val height = opts.outHeight
    requireTransfer(width in 1..65536 && height in 1..65536, "无法解码原图")
    opts.inJustDecodeBounds = false
    opts.inSampleSize = 1
    while (width.toLong() * height / opts.inSampleSize / opts.inSampleSize > outputBudget) {
        opts.inSampleSize *= 2
    }
    return FramePixels(decode(opts) ?: throw IOException("无法读取图像"), orientation)
}
