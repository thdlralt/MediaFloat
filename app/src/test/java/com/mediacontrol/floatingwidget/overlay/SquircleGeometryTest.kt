// Added by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sw2.io.mediafloat.model.WidgetAnchor
import kotlin.math.abs
import kotlin.math.pow

class SquircleGeometryTest {

    @Test
    fun sampleSuperellipsePoints_satisfiesSuperellipseEquationAndIsNotCircular() {
        val size = 100f
        val points = SquircleGeometry.sampleSuperellipsePoints(width = size, height = size)
        assertEquals(SquircleGeometry.DEFAULT_STEPS, points.size)

        val half = size / 2f
        val n = SquircleGeometry.DEFAULT_EXPONENT.toDouble()
        points.forEach { point ->
            val nx = abs((point.x - half) / half).toDouble()
            val ny = abs((point.y - half) / half).toDouble()
            val equation = nx.pow(n) + ny.pow(n)
            assertTrue("Expected superellipse equation ~1.0, got $equation", abs(equation - 1.0) < 0.001)
        }

        // At 45 degrees (step index 16 out of 128), a superellipse bulges outward past a circle (cos(45)=0.707).
        val diagonal = points[SquircleGeometry.DEFAULT_STEPS / 8]
        assertTrue(diagonal.x > half + half * 0.75f)
        assertTrue(diagonal.y > half + half * 0.75f)
    }

    @Test
    fun snapAnchor_snapsToNearestHorizontalEdge() {
        assertEquals(
            WidgetAnchor.Start,
            SquircleOverlayLayoutCalculator.snapAnchor(squircleX = 100, squircleSizePx = 156, screenWidthPx = 1080)
        )
        assertEquals(
            WidgetAnchor.End,
            SquircleOverlayLayoutCalculator.snapAnchor(squircleX = 700, squircleSizePx = 156, screenWidthPx = 1080)
        )
    }

    @Test
    fun computeBarPlacement_opensBesideLeftSquircleWithoutOverlapOrOffscreen() {
        val bar = SquircleOverlayLayoutCalculator.computeBarPlacement(
            squircleX = 0,
            squircleY = 400,
            squircleSizePx = 156,
            barWidthPx = 684,
            barHeightPx = 192,
            gapPx = 24,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )

        assertTrue(bar.x >= 156 + 24)
        assertTrue(bar.x + 684 <= 1080)
        assertTrue(bar.y >= 0 && bar.y + 192 <= 2400)
    }

    @Test
    fun computeBarPlacement_opensBesideRightSquircleWithoutOverlapOrOffscreen() {
        val squircleX = 1080 - 156
        val bar = SquircleOverlayLayoutCalculator.computeBarPlacement(
            squircleX = squircleX,
            squircleY = 400,
            squircleSizePx = 156,
            barWidthPx = 684,
            barHeightPx = 192,
            gapPx = 24,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )

        assertTrue(bar.x + 684 <= squircleX - 24)
        assertTrue(bar.x >= 0)
        assertTrue(bar.y >= 0 && bar.y + 192 <= 2400)
    }

    @Test
    fun computeBarPlacement_clampsVerticallyNearTopAndBottomEdges() {
        val topBar = SquircleOverlayLayoutCalculator.computeBarPlacement(
            squircleX = 0,
            squircleY = 0,
            squircleSizePx = 156,
            barWidthPx = 600,
            barHeightPx = 260,
            gapPx = 24,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertEquals(0, topBar.y)

        val bottomBar = SquircleOverlayLayoutCalculator.computeBarPlacement(
            squircleX = 0,
            squircleY = 2400 - 156,
            squircleSizePx = 156,
            barWidthPx = 600,
            barHeightPx = 260,
            gapPx = 24,
            screenWidthPx = 1080,
            screenHeightPx = 2400
        )
        assertEquals(2400 - 260, bottomBar.y)
    }

    @Test
    fun computeBarPlacement_fallsBackAboveOrBelowOnNarrowScreenWithoutOverlap() {
        val squircleX = 0
        val squircleY = 500
        val squircleSize = 156
        val barWidth = 800
        val barHeight = 200
        val screenWidth = 900
        val screenHeight = 1600

        val bar = SquircleOverlayLayoutCalculator.computeBarPlacement(
            squircleX = squircleX,
            squircleY = squircleY,
            squircleSizePx = squircleSize,
            barWidthPx = barWidth,
            barHeightPx = barHeight,
            gapPx = 24,
            screenWidthPx = screenWidth,
            screenHeightPx = screenHeight
        )

        assertTrue(bar.x >= 0 && bar.x + barWidth <= screenWidth)
        assertTrue(bar.y >= 0 && bar.y + barHeight <= screenHeight)
        val overlapsVertically = bar.y < squircleY + squircleSize && bar.y + barHeight > squircleY
        val overlapsHorizontally = bar.x < squircleX + squircleSize && bar.x + barWidth > squircleX
        assertTrue(!(overlapsVertically && overlapsHorizontally))
    }
}
