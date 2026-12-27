package studio.rollport

import androidx.exifinterface.media.ExifInterface
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Values are from the photo, never from the configured or last connected camera. */
data class CaptureInfo(
    val camera: String = "",
    val lens: String = "",
    val focal: String = "",
    val aperture: String = "",
    val shutter: String = "",
    val iso: String = "",
    val taken: LocalDateTime? = null
) {
    val settings get() = listOf(focal, aperture, shutter, iso).filter { it.isNotBlank() }
    val complete get() = camera.isNotBlank() && settings.size == 4

    fun withFallback(other: CaptureInfo) = CaptureInfo(
        camera.ifEmpty { other.camera }, lens.ifEmpty { other.lens },
        focal.ifEmpty { other.focal }, aperture.ifEmpty { other.aperture },
        shutter.ifEmpty { other.shutter }, iso.ifEmpty { other.iso }, taken ?: other.taken
    )
}

private val exifClock = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

internal fun exifDate(raw: String?): LocalDateTime? =
    raw?.let { runCatching { LocalDateTime.parse(it.trim(), exifClock) }.getOrNull() }

internal fun photoNumber(n: Double): String =
    String.format(Locale.ROOT, "%.1f", n).removeSuffix(".0")

internal fun exposureLabel(seconds: Double): String {
    if (!seconds.isFinite() || seconds <= 0) return ""
    if (seconds >= 0.5) return photoNumber(seconds) + "s"
    val denominator = 1 / seconds
    return if (denominator <= 10) "1/${photoNumber(denominator)}s"
        else "1/${denominator.roundToInt()}s"
}

internal fun captureInfo(exif: ExifInterface?): CaptureInfo {
    if (exif == null) return CaptureInfo()
    fun number(tag: String) = exif.getAttributeDouble(tag, Double.NaN).takeIf { it.isFinite() && it > 0 }
    fun text(tag: String) = exif.getAttribute(tag).orEmpty().substringBefore('\u0000')
        .filterNot { it.isISOControl() }.trim().take(96)
    return CaptureInfo(
        camera = text(ExifInterface.TAG_MODEL),
        lens = text(ExifInterface.TAG_LENS_MODEL),
        focal = number(ExifInterface.TAG_FOCAL_LENGTH)?.let { photoNumber(it) + "mm" }.orEmpty(),
        aperture = number(ExifInterface.TAG_F_NUMBER)?.let { "f/" + photoNumber(it) }.orEmpty(),
        shutter = number(ExifInterface.TAG_EXPOSURE_TIME)?.let(::exposureLabel).orEmpty(),
        iso = number(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO ${it.roundToInt()}" }.orEmpty(),
        taken = exifDate(text(ExifInterface.TAG_DATETIME_ORIGINAL))
    )
}
