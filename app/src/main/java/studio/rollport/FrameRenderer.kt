package studio.rollport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.min
import kotlin.math.roundToInt

/** One software renderer keeps the proportions, blur and typography identical in preview and export. */
internal class FrameRenderer(context: Context) {
    private val resources = context.applicationContext.resources
    private val regular by lazy { Typeface.create(resources.getFont(R.font.manrope), 500, false) }
    private val wordmark by lazy { Typeface.create("sans-serif-black", Typeface.BOLD_ITALIC) }
    private val signatures = mutableMapOf<SignatureFont, Typeface>()
    private fun script(font: SignatureFont): Typeface = signatures.getOrPut(font) {
        resources.getFont(font.fontRes)
    }

    fun render(source: FramePixels, spec: FrameSpec, mark: Imprint, maxPixels: Long): Bitmap {
        val plan = frameLayout(source.width, source.height, spec, mark, maxPixels)
        val result = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val w = plan.width.toFloat()
        val h = plan.height.toFloat()
        val rect = RectF(plan.left, plan.top, plan.left + plan.photoWidth, plan.top + plan.photoHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val light = spec.style == FrameStyle.WHITE
        when (spec.style) {
            FrameStyle.BLUR -> drawBackdrop(canvas, source, spec.blur, paint, rect, plan.unit)
            FrameStyle.BLACK -> canvas.drawColor(0xff151514.toInt())
            else -> canvas.drawColor(0xfffffefa.toInt())
        }
        if (spec.style == FrameStyle.BLUR) {
            val radius = min(rect.width(), rect.height()) * 0.036f
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
        }
        paint.color = Color.WHITE
        image(canvas, source, rect, paint)
        if (spec.style == FrameStyle.BLUR) canvas.restore()
        if (!mark.blank) {
            if (spec.style == FrameStyle.BLUR || spec.style == FrameStyle.NONE) {
                val top = if (spec.style == FrameStyle.BLUR) rect.bottom - 1 else
                    (2 * plan.textCenter - h - 0.045f * plan.unit).coerceAtLeast(0f)
                paint.shader = LinearGradient(0f, top, 0f, h, Color.TRANSPARENT, 0x68000000, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, top, w, h, paint)
                paint.shader = null
            }
            drawMark(canvas, plan, mark, spec, light)
        }
        return result
    }

    private fun image(canvas: Canvas, pixels: FramePixels, dest: RectF, paint: Paint) {
        val matrix = orientationMatrix(pixels.orientation)
        matrix.preTranslate(-pixels.bitmap.width / 2f, -pixels.bitmap.height / 2f)
        matrix.postScale(dest.width() / pixels.width, dest.height() / pixels.height)
        matrix.postTranslate(dest.centerX(), dest.centerY())
        canvas.drawBitmap(pixels.bitmap, matrix, paint)
    }

    private fun drawBackdrop(
        canvas: Canvas, source: FramePixels, strength: Int, paint: Paint, photo: RectF, unit: Float
    ) {
        val scale = 232f / maxOf(canvas.width, canvas.height)
        val w = (canvas.width * scale).roundToInt().coerceAtLeast(1)
        val h = (canvas.height * scale).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val zoom = maxOf(w.toFloat() / source.width, h.toFloat() / source.height)
        val dx = (w - source.width * zoom) / 2
        val dy = (h - source.height * zoom) / 2
        image(Canvas(small), source, RectF(dx, dy, w - dx, h - dy), paint)
        val pixels = IntArray(w * h)
        val scratch = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        val radius = 2 + (strength.coerceIn(0, 100) * 0.115f).roundToInt()
        repeat(3) {
            blurAxis(pixels, scratch, w, h, radius)
            blurAxis(scratch, pixels, h, w, radius)
        }
        small.setPixels(pixels, 0, w, 0, 0, w, h)
        // Shadow is part of the blurred background. Draw it once in the small buffer,
        // instead of blending many translucent layers over the full 30 MP output.
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xff141416.toInt()
            setShadowLayer(unit * scale * 0.036f, 0f, unit * scale * 0.007f, 0xc0000000.toInt())
        }
        val inset = RectF(photo.left * scale + 1, photo.top * scale + 1,
            photo.right * scale - 1, photo.bottom * scale - 1)
        val corner = min(inset.width(), inset.height()) * 0.036f
        Canvas(small).drawRoundRect(inset, corner, corner, shade)
        canvas.drawBitmap(small, null, Rect(0, 0, canvas.width, canvas.height), paint)
        small.recycle()
    }

    private fun drawMark(canvas: Canvas, plan: FrameLayout, mark: Imprint, spec: FrameSpec, light: Boolean) {
        val u = plan.unit
        val line = u * mark.lineHeight
        val signatureHeight = if (mark.signature.isNotEmpty()) u * 0.05f else 0f
        val center = plan.width / 2f
        val maxWidth = plan.width * 0.9f
        var y = plan.textCenter - (line * mark.lines + signatureHeight) / 2
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (light) 0xff181817.toInt() else Color.WHITE
            isLinearText = true
            if (spec.style == FrameStyle.BLUR || spec.style == FrameStyle.NONE) {
                setShadowLayer(u * 0.004f, 0f, u * 0.0006f, 0x95000000.toInt())
            }
        }
        fun text(value: String, face: Typeface, size: Float, available: Float, x: Float, middle: Float) {
            paint.typeface = face
            paint.textSize = size
            val bounds = Rect()
            paint.getTextBounds(value, 0, value.length, bounds)
            val factor = min(1f, min(available / bounds.width().coerceAtLeast(1),
                (if (face == regular || face == wordmark) line * 0.89f else signatureHeight * 0.91f) /
                    bounds.height().coerceAtLeast(1)))
            if (factor < 1f) {
                paint.textSize *= factor
                paint.getTextBounds(value, 0, value.length, bounds)
            }
            canvas.drawText(value, x - bounds.exactCenterX(), middle - bounds.exactCenterY(), paint)
        }
        if (mark.signature.isNotEmpty()) {
            val right = spec.style == FrameStyle.NONE && mark.lines == 0
            val box = if (right) maxWidth * 0.4f else maxWidth * 0.88f
            val x = if (right) plan.width * 0.76f else center
            text(mark.signature, script(spec.font), u * 0.044f, box, x, y + signatureHeight * 0.47f)
            y += signatureHeight
        }
        if (mark.model.isNotEmpty()) {
            val cy = y + line / 2
            if (mark.model.startsWith("NIKON ", ignoreCase = true)) {
                paint.typeface = wordmark
                paint.textSize = u * 0.0235f
                val brand = paint.measureText("Nikon")
                paint.typeface = regular
                paint.textSize = u * 0.0165f
                val model = paint.measureText(mark.model).coerceAtMost(maxWidth - brand - u * 0.02f)
                val gap = u * 0.016f
                text("Nikon", wordmark, u * 0.0235f, brand, center - (model + gap) / 2, cy)
                text(mark.model, regular, u * 0.0165f, model, center + (brand + gap) / 2, cy)
            } else {
                text(mark.model, regular, u * 0.018f, maxWidth, center, cy)
            }
            y += line
        }
        if (mark.exposure.isNotEmpty()) {
            text(mark.exposure, regular, u * 0.0148f, maxWidth, center, y + line / 2)
            y += line
        }
        if (mark.details.isNotEmpty()) {
            paint.alpha = 225
            text(mark.details, regular, u * 0.0132f, maxWidth, center, y + line / 2)
        }
    }
}

/** Sliding window, edge replication, and transposition for the next pass. */
internal fun blurAxis(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val n = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var r = 0
        var g = 0
        var b = 0
        for (k in -radius..radius) {
            val pixel = src[row + k.coerceIn(0, width - 1)]
            r += pixel ushr 16 and 255
            g += pixel ushr 8 and 255
            b += pixel and 255
        }
        for (x in 0 until width) {
            dst[x * height + y] = (255 shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            val add = src[row + (x + radius + 1).coerceAtMost(width - 1)]
            val remove = src[row + (x - radius).coerceAtLeast(0)]
            r += (add ushr 16 and 255) - (remove ushr 16 and 255)
            g += (add ushr 8 and 255) - (remove ushr 8 and 255)
            b += (add and 255) - (remove and 255)
        }
    }
}
