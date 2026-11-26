package com.waeasysticker.app.processing

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DetectedBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val label: String = "",
    val priority: Int = 0
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height.toLong()

    fun contains(x: Float, y: Float): Boolean =
        x >= left && x <= right && y >= top && y <= bottom

    fun clamped(maxWidth: Int, maxHeight: Int): DetectedBox {
        val l = left.coerceIn(0, (maxWidth - 1).coerceAtLeast(0))
        val t = top.coerceIn(0, (maxHeight - 1).coerceAtLeast(0))
        val r = right.coerceIn(l + 1, maxWidth.coerceAtLeast(l + 1))
        val b = bottom.coerceIn(t + 1, maxHeight.coerceAtLeast(t + 1))
        return copy(left = l, top = t, right = r, bottom = b)
    }
}

data class FitPlacement(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

object RegionSelectionMath {

    private const val MIN_BOX_SIDE_PX = 64
    private const val MAX_SCREEN_AREA_RATIO = 0.90

    /**
     * Picks the best detected image/view bounding box covering the user's tap point.
     * Filters out tiny icons and near-fullscreen layout containers, then prefers higher
     * priority (e.g. ImageView over generic container) and tighter (smaller) boxes.
     */
    fun findBestBoxAtPoint(
        x: Float,
        y: Float,
        boxes: List<DetectedBox>,
        screenWidth: Int,
        screenHeight: Int
    ): DetectedBox? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        val maxArea = screenWidth.toDouble() * screenHeight.toDouble() * MAX_SCREEN_AREA_RATIO

        val candidates = boxes
            .map { it.clamped(screenWidth, screenHeight) }
            .filter { box ->
                box.width >= MIN_BOX_SIDE_PX &&
                    box.height >= MIN_BOX_SIDE_PX &&
                    box.area.toDouble() <= maxArea &&
                    box.contains(x, y)
            }

        if (candidates.isEmpty()) return null

        return candidates.minWith(
            compareByDescending<DetectedBox> { it.priority }
                .thenBy { it.area }
        )
    }

    /**
     * Fallback crop box centered around a tap when neither view hierarchy nor multi-subject
     * segmentation identified a tighter region.
     */
    fun computeFallbackTapBox(
        x: Float,
        y: Float,
        screenWidth: Int,
        screenHeight: Int
    ): DetectedBox {
        val side = (min(screenWidth, screenHeight) * 0.52f).roundToInt()
            .coerceAtLeast(MIN_BOX_SIDE_PX)
        val half = side / 2
        val cx = x.roundToInt().coerceIn(half, (screenWidth - half).coerceAtLeast(half))
        val cy = y.roundToInt().coerceIn(half, (screenHeight - half).coerceAtLeast(half))
        return DetectedBox(
            left = cx - half,
            top = cy - half,
            right = cx + half,
            bottom = cy + half,
            label = "Tap region"
        ).clamped(screenWidth, screenHeight)
    }

    /**
     * Computes a bounding box from a freehand circle/lasso stroke or drag rectangle.
     */
    fun computeBoundsFromPoints(
        points: List<Pair<Float, Float>>,
        screenWidth: Int,
        screenHeight: Int,
        minSidePx: Int = MIN_BOX_SIDE_PX
    ): DetectedBox? {
        if (points.size < 2 || screenWidth <= 0 || screenHeight <= 0) return null
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for ((px, py) in points) {
            minX = min(minX, px)
            minY = min(minY, py)
            maxX = max(maxX, px)
            maxY = max(maxY, py)
        }
        val box = DetectedBox(
            left = minX.roundToInt(),
            top = minY.roundToInt(),
            right = maxX.roundToInt(),
            bottom = maxY.roundToInt(),
            label = "Custom selection"
        ).clamped(screenWidth, screenHeight)

        return if (box.width >= minSidePx && box.height >= minSidePx) box else null
    }

    /**
     * Computes aspect-ratio-preserving placement inside a square [targetSize] canvas with [paddingPx].
     */
    fun computeFitPlacement(
        srcWidth: Int,
        srcHeight: Int,
        targetSize: Int,
        paddingPx: Int
    ): FitPlacement {
        require(srcWidth > 0 && srcHeight > 0) { "Source dimensions must be positive" }
        val available = (targetSize - paddingPx * 2).coerceAtLeast(1)
        val scale = min(available.toFloat() / srcWidth, available.toFloat() / srcHeight)
        val drawW = (srcWidth * scale).roundToInt().coerceAtLeast(1)
        val drawH = (srcHeight * scale).roundToInt().coerceAtLeast(1)
        val left = (targetSize - drawW) / 2
        val top = (targetSize - drawH) / 2
        return FitPlacement(left = left, top = top, width = drawW, height = drawH)
    }
}
