package studio.rollport

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.rollport.ui.IntCropRect
import studio.rollport.ui.computeCenterCropSource
import studio.rollport.ui.coverFloatBounds

class TileCropTest {
    @Test fun squareGridUsesTheMiddleOfTheOrientedImage() {
        // The same capture before and after a 90-degree EXIF correction.
        assertEquals(IntCropRect(928, 0, 3712, 3712), computeCenterCropSource(5568, 3712, 340f, 340f))
        assertEquals(IntCropRect(0, 928, 3712, 3712), computeCenterCropSource(3712, 5568, 340f, 340f))
    }

    @Test fun matchingAspectDoesNotTrimAnyPixels() {
        assertEquals(IntCropRect(0, 0, 960, 640), computeCenterCropSource(960, 640, 513f, 342f))
        assertEquals(IntCropRect(0, 0, 640, 960), computeCenterCropSource(640, 960, 342f, 513f))
    }

    @Test fun mosaicAndCoverCropsAreBoundedCenteredAndKeepOneWholeAxis() {
        for ((w, h) in listOf(161 to 107, 107 to 161, 600 to 600, 480 to 320, 320 to 480)) {
            for ((tw, th) in listOf(1 to 1, 2 to 3, 3 to 2, 9 to 16, 16 to 9, 421 to 449, 740 to 211)) {
                val crop = computeCenterCropSource(w, h, tw.toFloat(), th.toFloat())
                assertTrue(crop.width in 1..w && crop.height in 1..h)
                assertTrue(crop.left in 0..(w - crop.width) && crop.top in 0..(h - crop.height))
                assertTrue(abs(2 * crop.left + crop.width - w) <= 1)
                assertTrue(abs(2 * crop.top + crop.height - h) <= 1)
                if (w * th > h * tw) {
                    assertEquals(h, crop.height)
                    assertEquals(h.toDouble() * tw / th, crop.width.toDouble(), 0.5)
                } else {
                    assertEquals(w, crop.width)
                    assertEquals(w.toDouble() * th / tw, crop.height.toDouble(), 0.5)
                }
            }
        }
    }

    @Test fun pinchBoundsCoverFractionalEdgesEvenWhenPartiallyOffscreen() {
        assertEquals(IntCropRect(9, -32, 342, 201), coverFloatBounds(9.75f, -31.5f, 340.5f, 200.25f))
        assertEquals(IntCropRect(9, 18, 340, 200), coverFloatBounds(9f, 18f, 340f, 200f))
        assertEquals(IntCropRect(-1, 0, 2, 1), coverFloatBounds(-0.25f, 0f, 0.75f, 0.5f))
    }

    @Test fun emptyOrNonFiniteGeometryDoesNotProduceADrawableTile() {
        val empty = IntCropRect(0, 0, 0, 0)
        for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(empty, coverFloatBounds(0f, 0f, invalid, 10f))
            assertEquals(empty, coverFloatBounds(0f, 0f, 10f, invalid))
        }
        assertEquals(empty, computeCenterCropSource(0, 480, 64f, 64f))
        assertEquals(empty, computeCenterCropSource(640, 0, 64f, 64f))
    }
}
