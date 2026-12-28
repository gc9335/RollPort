package studio.rollport.ui

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class IntCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

/**
 * 将浮点目标矩形向外取整覆盖全部亚像素（floor 到 ceil），
 * 配合外层矩形/圆角裁切彻底避免边缘漏出 1px 背景缝。
 */
internal fun coverFloatBounds(
    left: Float,
    top: Float,
    width: Float,
    height: Float
): IntCropRect {
    if (!left.isFinite() || !top.isFinite() || !width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
        return IntCropRect(0, 0, 0, 0)
    }
    val dstLeft = floor(left.toDouble()).toInt()
    val dstTop = floor(top.toDouble()).toInt()
    val dstRight = ceil((left + width).toDouble()).toInt()
    val dstBottom = ceil((top + height).toDouble()).toInt()
    return IntCropRect(
        left = dstLeft,
        top = dstTop,
        width = (dstRight - dstLeft).coerceAtLeast(1),
        height = (dstBottom - dstTop).coerceAtLeast(1)
    )
}

/**
 * 按已校正方向的实际图片像素尺寸，计算等比中心裁切铺满目标矩形的源图区域（0 变形、不越界）。
 */
internal fun computeCenterCropSource(
    imageWidth: Int,
    imageHeight: Int,
    targetWidth: Float,
    targetHeight: Float
): IntCropRect {
    if (imageWidth <= 0 || imageHeight <= 0) {
        return IntCropRect(0, 0, 0, 0)
    }
    if (!targetWidth.isFinite() || !targetHeight.isFinite() || targetWidth <= 0f || targetHeight <= 0f) {
        return IntCropRect(0, 0, imageWidth, imageHeight)
    }
    val imgRatio = imageWidth.toDouble() / imageHeight.toDouble()
    val dstRatio = targetWidth.toDouble() / targetHeight.toDouble()
    return if (imgRatio > dstRatio) {
        val srcW = (imageHeight.toDouble() * dstRatio).roundToInt().coerceIn(1, imageWidth)
        val srcLeft = ((imageWidth - srcW) / 2).coerceIn(0, imageWidth - srcW)
        IntCropRect(left = srcLeft, top = 0, width = srcW, height = imageHeight)
    } else {
        val srcH = (imageWidth.toDouble() / dstRatio).roundToInt().coerceIn(1, imageHeight)
        val srcTop = ((imageHeight - srcH) / 2).coerceIn(0, imageHeight - srcH)
        IntCropRect(left = 0, top = srcTop, width = imageWidth, height = srcH)
    }
}
