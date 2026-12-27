package studio.rollport.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import java.util.Locale
import studio.rollport.Photo
import studio.rollport.R

// Packaged locally. The system supplies CJK glyphs that are absent from Manrope.
@OptIn(ExperimentalTextApi::class)
internal val RollSans = FontFamily(
    listOf(400, 500, 600, 700, 800).map { weight ->
        Font(
            resId = R.font.manrope,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight))
        )
    }
)

internal object RollPalette {
    val Paper = Color(0xFFF6F5F1)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSubtle = Color(0xFFF0EDE5)
    val SurfacePressed = Color(0xFFE7E3D9)
    val Border = Color(0xFFE6E2D8)
    val BorderStrong = Color(0xFFD4CFC2)

    val Ink = Color(0xFF1A1A18)
    val InkSecondary = Color(0xFF6A6760)
    val InkMuted = Color(0xFF79756E)

    val Accent = Color(0xFFB74B2A)
    val AccentSoft = Color(0xFFF5EAE5)

    val Ready = Color(0xFF2D7A53)

    val Error = Color(0xFFC4432B)
    val ErrorSoft = Color(0xFFF9EAE6)

    val OnDark = Color(0xFFFAF9F6)
    val Scrim = Color(0x661A1A18)
}

private val RollLightColorScheme = lightColorScheme(
    primary = RollPalette.Ink,
    onPrimary = RollPalette.OnDark,
    secondary = RollPalette.Accent,
    onSecondary = RollPalette.OnDark,
    background = RollPalette.Paper,
    onBackground = RollPalette.Ink,
    surface = RollPalette.Surface,
    onSurface = RollPalette.Ink,
    surfaceVariant = RollPalette.SurfaceSubtle,
    onSurfaceVariant = RollPalette.InkSecondary,
    outline = RollPalette.Border,
    error = RollPalette.Error,
    onError = RollPalette.OnDark
)

@Composable
internal fun RollTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RollLightColorScheme,
    ) {
        ProvideTextStyle(TextStyle(fontFamily = RollSans, fontFeatureSettings = "pnum"), content)
    }
}

private val WordmarkScript = FontFamily(Font(R.font.greatvibes))

@Composable
internal fun RollPortWordmark(modifier: Modifier = Modifier, fontSize: TextUnit = 41.sp) {
    Text(
        buildAnnotatedString {
            append("Roll")
            withStyle(SpanStyle(color = RollPalette.InkSecondary)) { append("Port") }
        }, modifier = modifier, color = RollPalette.Ink,
        fontFamily = WordmarkScript, fontSize = fontSize, lineHeight = fontSize * 1.15f,
        maxLines = 1, softWrap = false
    )
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return if (kb < 10.0) {
            String.format(Locale.US, "%.1f KB", kb)
        } else {
            String.format(Locale.US, "%.0f KB", kb)
        }
    }
    val mb = kb / 1024.0
    if (mb < 1024.0) {
        return String.format(Locale.US, "%.1f MB", mb)
    }
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

internal fun formatMbps(mbps: Double): String {
    if (!mbps.isFinite() || mbps <= 0.0) return "0.0 MB/s"
    return if (mbps >= 100.0) {
        String.format(Locale.US, "%.0f MB/s", mbps)
    } else {
        String.format(Locale.US, "%.1f MB/s", mbps)
    }
}

internal fun photoFormatTag(photo: Photo): String {
    val ext = photo.name.substringAfterLast('.', "").uppercase(Locale.US)
    return when {
        ext == "NEF" || ext == "NRW" -> ext
        photo.raw -> if (ext.isNotEmpty() && ext.length <= 4) ext else "RAW"
        ext == "JPEG" -> "JPG"
        ext.isNotEmpty() && ext.length <= 4 -> ext
        else -> "IMG"
    }
}

private val PtpTimestampRegex = Regex("""^(\d{4})(\d{2})(\d{2})[Tt ](\d{2})(\d{2})(?:\d{2})?.*$""")
private val IsoExifTimestampRegex = Regex("""^(\d{4})[-:./](\d{1,2})[-:./](\d{1,2})[Tt ](\d{1,2}):(\d{2})(?::\d{2})?.*$""")
private val CompactDateRegex = Regex("""^(\d{4})(\d{2})(\d{2})$""")
private val DigitSeparatorTRegex = Regex("""(?<=\d)[Tt](?=\d)""")

internal fun formatTakenTime(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    PtpTimestampRegex.matchEntire(trimmed)?.let { m ->
        val (y, mo, d, h, mi) = m.destructured
        return "$y.$mo.$d $h:$mi"
    }
    IsoExifTimestampRegex.matchEntire(trimmed)?.let { m ->
        val (y, mo, d, h, mi) = m.destructured
        return "$y.${mo.padStart(2, '0')}.${d.padStart(2, '0')} ${h.padStart(2, '0')}:$mi"
    }
    CompactDateRegex.matchEntire(trimmed)?.let { m ->
        val (y, mo, d) = m.destructured
        return "$y.$mo.$d"
    }
    return trimmed.replace(DigitSeparatorTRegex, " ")
}

internal fun photoSpecLine(photo: Photo, taken: java.time.LocalDateTime? = null): String {
    val parts = mutableListOf<String>()
    if (photo.size > 0L) {
        parts += formatBytes(photo.size)
    }
    if (photo.width > 0 && photo.height > 0) {
        parts += "${photo.width}×${photo.height}"
    }
    if (taken != null) {
        parts += taken.format(java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm", Locale.ROOT))
    } else if (photo.taken.isNotBlank()) {
        val formatted = formatTakenTime(photo.taken)
        if (formatted.isNotEmpty()) {
            parts += formatted
        }
    }
    return parts.joinToString(" · ")
}
