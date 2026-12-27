package studio.rollport

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class FrameTest {
    private val tags = CaptureInfo("NIKON Z 30", "NIKKOR Z DX 16-50mm", "50mm", "f/6.3", "1/60s", "ISO 1800",
        LocalDateTime.of(2022, 7, 26, 15, 56, 46))

    @Test fun allAvailableFieldsStartEnabled() {
        val result = FrameSpec().imprint(tags, null)
        assertEquals("NIKON Z 30", result.model)
        assertEquals("50mm   f/6.3   1/60s   ISO 1800", result.exposure)
        assertEquals("2022.07.26   15:56", result.time)
        assertEquals(tags.lens, result.lens)
        assertEquals("", result.signature)
        assertTrue(FrameSpec().imprint(CaptureInfo(), null).blank)
    }

    @Test fun timeAndSignatureAreIndependentAndNoFakeTimestamp() {
        val settings = FrameSpec(fields = setOf(StampField.TIME), showSignature = true, signature = "  墨影  ")
        val result = settings.imprint(tags, null)
        assertEquals("2022.07.26   15:56", result.time)
        assertEquals("墨影", result.signature)
        assertTrue(result.exposure.isBlank() && result.model.isBlank())
        assertEquals("", settings.imprint(CaptureInfo(), null).time)
        val photo = Photo(7L, "test.jpg", 15, 0, 0, "20241231T143052", false)
        assertEquals("2024.12.31   14:30", settings.imprint(CaptureInfo(), Shot(7L, photo)).time)
        assertEquals("2024.12.31", settings.imprint(CaptureInfo(), Shot(7L, photo.copy(taken = "20241231"))).time)
    }

    @Test fun realExifTakesPriorityAndFallbackOnlyFillsGaps() {
        val jpeg = CaptureInfo(camera = "Z 30", iso = "ISO 100")
        assertEquals(tags.copy(camera = "Z 30", iso = "ISO 100"), jpeg.withFallback(tags))
        assertEquals(tags.taken, exifDate("2022:07:26 15:56:46"))
        assertNull(exifDate("2022:02:30 15:56:46"))
        assertEquals("1/320s", exposureLabel(1.0 / 320))
        assertEquals("1/2.5s", exposureLabel(0.4))
        assertEquals("1.3s", exposureLabel(1.3))
        assertEquals("", exposureLabel(0.0))
        assertEquals("75", photoNumber(75.0))
        assertEquals("7.1", photoNumber(7.1))
    }

    @Test fun defaultLandscapeKeepsTheReferenceProportionsAndPhotoPixels() {
        val spec = FrameSpec()
        val layout = frameLayout(4920, 3280, spec, spec.imprint(tags, null), 32_000_000L)
        assertEquals(6000, layout.width)
        assertEquals(4000, layout.height)
        assertEquals(540f, layout.left, 0.1f)
        assertEquals(240f, layout.top, 0.1f)
        assertEquals(4920f, layout.photoWidth, 0.1f)
        assertEquals(3280f, layout.photoHeight, 0.1f)
        assertEquals(3760f, layout.textCenter, 0.1f)
    }

    @Test fun longCaptionsGrowTheFooterAndSmallMemoryNeverChangesThePhotoRatio() {
        for ((w, h) in listOf(5568 to 3712, 3712 to 5568, 8000 to 1500, 2000 to 2000)) {
            for (style in FrameStyle.entries) {
                val spec = FrameSpec(style = style, inset = 4, showSignature = true,
                    signature = "Travel Diary")
                val plan = frameLayout(w, h, spec, spec.imprint(tags, null), 4_000_000)
                assertTrue(plan.width.toLong() * plan.height < 4_006_000)
                assertEquals(w.toFloat() / h, plan.photoWidth / plan.photoHeight, .0001f)
                assertTrue(plan.left >= 0f && plan.top >= 0f)
                if (style == FrameStyle.NONE) {
                    assertEquals(0f, plan.left, 0f)
                    assertEquals(0f, plan.top, 0f)
                } else {
                    assertTrue(plan.textCenter - plan.unit * .063f > plan.top + plan.photoHeight)
                    assertTrue(plan.textCenter + plan.unit * .063f < plan.height)
                }
            }
        }
    }

    @Test fun everyRatioKeepsTheWholePhotoAndParametersWithinTheCanvas() {
        for ((w, h) in listOf(5568 to 3712, 3712 to 5568, 1280 to 720, 800 to 4100)) {
            for (ratio in FrameRatio.entries) for (border in listOf(4, 9, 16)) {
                val spec = FrameSpec(ratio = ratio, inset = border, showSignature = true, signature = "RollPort")
                val mark = spec.imprint(tags, null)
                val layout = frameLayout(w, h, spec, mark, 22_000_000L)
                val target = if (ratio == FrameRatio.ORIGINAL) w.toFloat() / h else ratio.aspect
                assertEquals(target, layout.width.toFloat() / layout.height, .001f)
                assertEquals(w.toFloat() / h, layout.photoWidth / layout.photoHeight, .0001f)
                assertTrue(layout.left > 0 && layout.top > 0)
                assertTrue(layout.left + layout.photoWidth <= layout.width)
                assertTrue(layout.textCenter - mark.blockHeight * layout.unit / 2 >= layout.top + layout.photoHeight)
                assertTrue(layout.textCenter + mark.blockHeight * layout.unit / 2 <= layout.height)
            }
        }
    }

    @Test fun uncheckedFieldsNeverReturnAndEachImageGetsItsOwnSettings() {
        val choice = FrameSpec(fields = setOf(StampField.ISO, StampField.SHUTTER))
        val first = choice.imprint(tags, null)
        val second = choice.imprint(tags.copy(iso = "ISO 200", shutter = "1/320s"), null)
        assertEquals("1/60s   ISO 1800", first.exposure)
        assertEquals("1/320s   ISO 200", second.exposure)
        assertTrue(first.details.isEmpty())
        assertTrue(first.model.isEmpty())
        assertTrue(choice.imprint(CaptureInfo(), null).blank)
        assertTrue(FrameSpec(fields = emptySet()).imprint(tags, null).blank)
    }

    @Test fun blurPreservesFlatColorsAndDiffusesHardEdgesWithNoBlackBorder() {
        val flat = IntArray(21) { 0xff3366cc.toInt() }
        val dst = IntArray(21)
        blurAxis(flat, dst, 3, 7, 13)
        assertArrayEquals(flat, dst)
        val stripe = intArrayOf(0xff000000.toInt(), 0xff000000.toInt(), 0xffffffff.toInt(), 0xffffffff.toInt())
        val line = IntArray(4)
        blurAxis(stripe, line, 4, 1, 1)
        assertEquals(listOf(0, 85, 170, 255), line.map { it and 255 })
    }
}
