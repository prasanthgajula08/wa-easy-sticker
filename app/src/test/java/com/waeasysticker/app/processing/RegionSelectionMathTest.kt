package com.waeasysticker.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionSelectionMathTest {

    @Test
    fun findBestBoxAtPoint_prefersHighestPriorityAndTightestBox() {
        val outerCard = DetectedBox(50, 100, 1000, 1200, label = "CardView", priority = 3)
        val innerImage = DetectedBox(100, 200, 700, 800, label = "ImageView", priority = 9)
        val fullscreenContainer = DetectedBox(0, 0, 1080, 2340, label = "FrameLayout", priority = 9)
        val tinyIcon = DetectedBox(380, 480, 410, 510, label = "ImageView", priority = 9)

        val chosen = RegionSelectionMath.findBestBoxAtPoint(
            x = 400f,
            y = 500f,
            boxes = listOf(outerCard, innerImage, fullscreenContainer, tinyIcon),
            screenWidth = 1080,
            screenHeight = 2340
        )

        assertNotNull(chosen)
        assertEquals(innerImage, chosen)
    }

    @Test
    fun findBestBoxAtPoint_returnsNullWhenNoCandidateContainsTap() {
        val image = DetectedBox(100, 200, 500, 600, label = "ImageView", priority = 9)
        val chosen = RegionSelectionMath.findBestBoxAtPoint(
            x = 900f,
            y = 1800f,
            boxes = listOf(image),
            screenWidth = 1080,
            screenHeight = 2340
        )
        assertNull(chosen)
    }

    @Test
    fun computeFallbackTapBox_clampsInsideScreenEdges() {
        val box = RegionSelectionMath.computeFallbackTapBox(
            x = 15f,
            y = 2330f,
            screenWidth = 1080,
            screenHeight = 2340
        )
        assertTrue(box.left >= 0)
        assertTrue(box.top >= 0)
        assertTrue(box.right <= 1080)
        assertTrue(box.bottom <= 2340)
        assertTrue(box.width >= 64 && box.height >= 64)
    }

    @Test
    fun computeBoundsFromPoints_buildsClampedBoundingBox() {
        val pts = listOf(120f to 300f, 520f to 310f, 500f to 760f, 110f to 750f)
        val box = RegionSelectionMath.computeBoundsFromPoints(pts, 1080, 2340)
        assertNotNull(box)
        assertEquals(110, box!!.left)
        assertEquals(300, box.top)
        assertEquals(520, box.right)
        assertEquals(760, box.bottom)
    }

    @Test
    fun computeFitPlacement_preservesAspectRatioAndCentersInside512Canvas() {
        val placement = RegionSelectionMath.computeFitPlacement(
            srcWidth = 800,
            srcHeight = 400,
            targetSize = 512,
            paddingPx = 16
        )
        assertEquals(480, placement.width)
        assertEquals(240, placement.height)
        assertEquals(16, placement.left)
        assertEquals(136, placement.top)
    }
}
