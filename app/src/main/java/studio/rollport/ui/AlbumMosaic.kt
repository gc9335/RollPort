package studio.rollport.ui

import studio.rollport.Shot

internal data class MosaicCell(
    val shot: Shot,
    val span: Int,
    val heightFactor: Float
)

internal fun mosaicSpanCols(baseCols: Int): Int {
    val safeCols = baseCols.coerceIn(2, 12)
    return if (safeCols == 2) 6 else safeCols * 2
}

/**
 * 保持 Shot 原始顺序从左到右、从上到下生成拼图墙单元，
 * 通过倒数第二行平衡分配避免末尾孤立 1 张拉成超扁横条。
 */
internal fun buildMosaicCells(shots: List<Shot>, baseCols: Int): List<MosaicCell> {
    if (shots.isEmpty()) return emptyList()
    val safeCols = baseCols.coerceIn(2, 12)
    val spanCols = mosaicSpanCols(safeCols)
    val out = ArrayList<MosaicCell>(shots.size)
    var i = 0
    var rowIdx = 0
    while (i < shots.size) {
        val rem = shots.size - i
        val rowSpans: IntArray
        val rowHeightFactor: Float

        val balancedTail = balancedTailSpans(rem, safeCols, spanCols, rowIdx)
        if (balancedTail != null) {
            rowSpans = balancedTail.first
            rowHeightFactor = balancedTail.second
        } else if (safeCols == 2) {
            when (rowIdx % 3) {
                0 -> { rowSpans = intArrayOf(4, 2); rowHeightFactor = 1.18f }
                1 -> { rowSpans = intArrayOf(2, 4); rowHeightFactor = 1.18f }
                else -> { rowSpans = intArrayOf(3, 3); rowHeightFactor = 1.02f }
            }
        } else if (safeCols == 3) {
            when (rowIdx % 4) {
                0 -> { rowSpans = intArrayOf(4, 2); rowHeightFactor = 1.24f }
                1 -> { rowSpans = intArrayOf(2, 2, 2); rowHeightFactor = 0.96f }
                2 -> { rowSpans = intArrayOf(2, 4); rowHeightFactor = 1.24f }
                else -> { rowSpans = intArrayOf(3, 3); rowHeightFactor = 1.10f }
            }
        } else {
            val heroRowCount = (safeCols - 1).coerceAtLeast(2)
            when {
                rowIdx % 3 == 0 -> {
                    rowSpans = IntArray(heroRowCount) { idx -> if (idx == 0) 4 else 2 }
                    rowHeightFactor = 1.16f
                }
                rowIdx % 3 == 1 -> {
                    rowSpans = IntArray(safeCols) { 2 }
                    rowHeightFactor = 0.94f
                }
                else -> {
                    rowSpans = IntArray(heroRowCount) { idx -> if (idx == heroRowCount - 1) 4 else 2 }
                    rowHeightFactor = 1.16f
                }
            }
        }

        for (span in rowSpans) {
            if (i >= shots.size) break
            out.add(MosaicCell(shots[i], span, rowHeightFactor))
            i++
        }
        rowIdx++
    }
    return out
}

/**
 * 日历底部收起态单行拼图权重分配：
 * 返回 (每张可见图权重, 右侧留白权重)，保证 1/2/3/4/5+ 张均有主次大小变化且避免超扁拉伸。
 */
internal fun collapsedMosaicWeights(visibleCount: Int, maxSlots: Int): Pair<List<Float>, Float> {
    val count = visibleCount.coerceIn(0, maxSlots)
    if (count == 0) return emptyList<Float>() to 0f
    return when {
        count == 1 -> listOf(1.65f) to 3.15f
        count == 2 -> listOf(1.65f, 1.05f) to 2.10f
        count == 3 -> listOf(1.60f, 0.95f, 1.25f) to 1.00f
        count == 4 -> listOf(1.60f, 0.95f, 1.25f, 1.00f) to 0f
        else -> listOf(1.55f, 0.92f, 1.22f, 0.92f, 1.05f).take(count) to 0f
    }
}

private fun balancedTailSpans(rem: Int, baseCols: Int, spanCols: Int, rowIdx: Int): Pair<IntArray, Float>? {
    if (rem == 1) {
        val factor = (baseCols * 0.56f).coerceIn(1.12f, 2.4f)
        return intArrayOf(spanCols) to factor
    }
    if (rem == 2) {
        val spans = if (baseCols <= 3) {
            if (rowIdx % 2 == 0) intArrayOf(4, 2) else intArrayOf(2, 4)
        } else {
            fillSpansEvenly(spanCols, 2)
        }
        val factor = (baseCols * 0.36f).coerceIn(1.12f, 1.85f)
        return spans to factor
    }
    val normalCount = when {
        baseCols == 2 -> 2
        baseCols == 3 -> if (rowIdx % 4 == 1) 3 else 2
        rowIdx % 3 == 1 -> baseCols
        else -> (baseCols - 1).coerceAtLeast(2)
    }
    if (rem < normalCount) {
        val factor = if (rem <= 3 && baseCols >= 5) 1.32f else 1.06f
        return fillSpansEvenly(spanCols, rem) to factor
    }
    if (rem - normalCount == 1) {
        if (rem <= baseCols) {
            return fillSpansEvenly(spanCols, rem) to 0.98f
        }
        val firstRow = (rem + 1) / 2
        val factor = if (firstRow <= 3 && baseCols >= 5) 1.24f else 1.08f
        return fillSpansEvenly(spanCols, firstRow) to factor
    }
    return null
}

private fun fillSpansEvenly(totalSpan: Int, count: Int): IntArray {
    if (count <= 1) return intArrayOf(totalSpan)
    val base = totalSpan / count
    val extra = totalSpan % count
    return IntArray(count) { idx -> base + if (idx < extra) 1 else 0 }
}
