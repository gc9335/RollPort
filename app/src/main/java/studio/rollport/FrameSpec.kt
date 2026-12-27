package studio.rollport

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class FrameStyle { BLUR, WHITE, BLACK, NONE }
enum class SignatureFont(val sample: String, val fontRes: Int) {
    WEN_KAI("霞鹜文楷", R.font.wenkai),
    MA_SHAN("马善政", R.font.mashanzheng),
    KALAM("Kalam", R.font.kalam),
    SACRAMENTO("Sacramento", R.font.sacramento),
    VIBES("Great Vibes", R.font.greatvibes),
    ALLURA("Allura", R.font.allura),
    LONG_CANG("龙藏", R.font.longcang)
}
enum class FrameRatio(val x: Int, val y: Int) {
    ORIGINAL(0, 1), SQUARE(1, 1), PORTRAIT(4, 5), THREE_FOUR(3, 4),
    STORY(9, 16), CLASSIC(3, 2), FOUR_THREE(4, 3), WIDE(16, 9);

    val title get() = if (this == ORIGINAL) "原图" else "$x:$y"
    val aspect get() = x.toFloat() / y
}

enum class StampField(val title: String) {
    CAMERA("机型"), LENS("镜头"), FOCAL("焦距"), APERTURE("光圈"), SHUTTER("快门"), ISO("ISO"), TIME("时间")
}

data class FrameSpec(
    val style: FrameStyle = FrameStyle.BLUR,
    val ratio: FrameRatio = FrameRatio.ORIGINAL,
    val inset: Int = 9,
    val blur: Int = 55,
    val fields: Set<StampField> = StampField.entries.toSet(),
    val showSignature: Boolean = false,
    val signature: String = "",
    val font: SignatureFont = SignatureFont.WEN_KAI
)

internal data class Imprint(
    val model: String, val exposure: String, val time: String, val signature: String, val lens: String = ""
) {
    val details get() = listOf(lens, time).filter { it.isNotBlank() }.joinToString("    ·    ")
    val lines get() = listOf(model, exposure, details).count { it.isNotEmpty() }
    val blank get() = lines == 0 && signature.isEmpty()
    val lineHeight get() = if (lines >= 3) 0.022f else 0.025f
    val blockHeight get() = lines * lineHeight + if (signature.isEmpty()) 0f else 0.05f
}

private val imprintTime = DateTimeFormatter.ofPattern("yyyy.MM.dd   HH:mm", Locale.ROOT)
private val imprintDate = DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.ROOT)

internal fun FrameSpec.imprint(info: CaptureInfo, shot: Shot?): Imprint {
    val date = (info.taken ?: shot?.captured)?.format(imprintTime) ?: shot?.date?.format(imprintDate)
    fun value(field: StampField, text: String) = if (field in fields) text else ""
    val settings = listOf(
        value(StampField.FOCAL, info.focal), value(StampField.APERTURE, info.aperture),
        value(StampField.SHUTTER, info.shutter), value(StampField.ISO, info.iso)
    )
    return Imprint(
        value(StampField.CAMERA, info.camera), settings.filter { it.isNotBlank() }.joinToString("   "),
        value(StampField.TIME, date.orEmpty()),
        if (showSignature) cleanSignature(signature) else "",
        value(StampField.LENS, info.lens)
    )
}

internal data class FrameLayout(
    val width: Int, val height: Int, val left: Float, val top: Float,
    val photoWidth: Float, val photoHeight: Float, val unit: Float, val textCenter: Float
)

/** Fit the complete photo inside the requested canvas. Only the blurred backdrop is cropped. */
internal fun frameLayout(
    width: Int, height: Int, spec: FrameSpec, imprint: Imprint, maxPixels: Long
): FrameLayout {
    require(width > 0 && height > 0 && maxPixels > 0)
    val plain = spec.style == FrameStyle.NONE
    val border = if (plain) 0f else spec.inset.coerceIn(4, 16) / 100f
    val photoAspect = width.toFloat() / height
    val aspect = if (plain || spec.ratio == FrameRatio.ORIGINAL) photoAspect else spec.ratio.aspect
    // Work in fractions of output width so the preview and file use identical geometry.
    val h = 1f / aspect
    val unit = min(if (h > 1f) 1.32f else 1f, h * 1.6f)
    val block = unit * imprint.blockHeight
    val topMin = if (imprint.blank) h * border else h * border * 2f / 3f
    val footerMin = when {
        plain -> 0f
        imprint.blank -> h * border
        else -> max(h * 2f * border - topMin, block + unit * .014f)
    }
    val pw = min(1f - 2f * border, (h - topMin - footerMin) * photoAspect)
    val ph = pw / photoAspect
    val top = topMin + (h - ph - topMin - footerMin).coerceAtLeast(0f) / 2
    val y = if (plain) h - block / 2 - unit * .026f else top + ph + min((h - top - ph) / 2,
        block / 2 + unit * .025f)
    val limit = min(width / pw, sqrt(maxPixels.toFloat() / h))
    // Use full integer multiples of a chosen ratio, including on small portrait sources.
    val step = spec.ratio.x
    val scale = if (plain || step == 0 || limit < step) limit else (limit / step).toInt() * step.toFloat()
    return FrameLayout(
        scale.roundToInt().coerceAtLeast(1), (scale * h).roundToInt().coerceAtLeast(1),
        (1 - pw) / 2f * scale, top * scale, pw * scale, ph * scale, unit * scale, y * scale
    )
}
