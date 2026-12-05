// Added by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import sw2.io.mediafloat.model.WidgetAnchor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

internal data class SquirclePoint(
    val x: Float,
    val y: Float
)

internal data class IntOffsetPx(
    val x: Int,
    val y: Int
)

internal object SquircleGeometry {
    const val DEFAULT_EXPONENT = 4.2f
    const val DEFAULT_STEPS = 128

    fun sampleSuperellipsePoints(
        width: Float,
        height: Float,
        inset: Float = 0f,
        exponent: Float = DEFAULT_EXPONENT,
        steps: Int = DEFAULT_STEPS
    ): List<SquirclePoint> {
        if (width <= 0f || height <= 0f || steps < 4) {
            return emptyList()
        }

        val cx = width / 2f
        val cy = height / 2f
        val rx = (cx - inset).coerceAtLeast(0f)
        val ry = (cy - inset).coerceAtLeast(0f)
        val power = 2.0 / exponent.coerceAtLeast(2f)

        return List(steps) { index ->
            val theta = (2.0 * PI * index) / steps
            val cosTheta = cos(theta)
            val sinTheta = sin(theta)
            val x = cx + rx * sign(cosTheta).toFloat() * abs(cosTheta).pow(power).toFloat()
            val y = cy + ry * sign(sinTheta).toFloat() * abs(sinTheta).pow(power).toFloat()
            SquirclePoint(x = x, y = y)
        }
    }
}

internal object SquircleOverlayLayoutCalculator {
    const val SQUIRCLE_SIZE_DP = 52
    const val BAR_GAP_DP = 8

    fun snapAnchor(
        squircleX: Int,
        squircleSizePx: Int,
        screenWidthPx: Int
    ): WidgetAnchor {
        return if (squircleX + squircleSizePx / 2 <= screenWidthPx / 2) {
            WidgetAnchor.Start
        } else {
            WidgetAnchor.End
        }
    }

    fun squirclePositionPx(
        anchor: WidgetAnchor,
        yOffsetPx: Int,
        squircleSizePx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): IntOffsetPx {
        val maxX = (screenWidthPx - squircleSizePx).coerceAtLeast(0)
        val maxY = (screenHeightPx - squircleSizePx).coerceAtLeast(0)
        val x = when (anchor) {
            WidgetAnchor.Start -> 0
            WidgetAnchor.End -> maxX
        }
        return IntOffsetPx(
            x = x,
            y = yOffsetPx.coerceIn(0, maxY)
        )
    }

    fun computeBarPlacement(
        squircleX: Int,
        squircleY: Int,
        squircleSizePx: Int,
        barWidthPx: Int,
        barHeightPx: Int,
        gapPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): IntOffsetPx {
        val maxBarX = (screenWidthPx - barWidthPx).coerceAtLeast(0)
        val maxBarY = (screenHeightPx - barHeightPx).coerceAtLeast(0)
        val centeredBarY = (squircleY + (squircleSizePx - barHeightPx) / 2).coerceIn(0, maxBarY)

        val rightCandidateX = squircleX + squircleSizePx + gapPx
        val leftCandidateX = squircleX - gapPx - barWidthPx
        val fitsRight = rightCandidateX + barWidthPx <= screenWidthPx
        val fitsLeft = leftCandidateX >= 0
        val preferRight = squircleX + squircleSizePx / 2 <= screenWidthPx / 2

        return when {
            preferRight && fitsRight -> IntOffsetPx(x = rightCandidateX, y = centeredBarY)
            !preferRight && fitsLeft -> IntOffsetPx(x = leftCandidateX, y = centeredBarY)
            fitsRight -> IntOffsetPx(x = rightCandidateX, y = centeredBarY)
            fitsLeft -> IntOffsetPx(x = leftCandidateX, y = centeredBarY)
            else -> {
                val fallbackX = if (preferRight) {
                    maxBarX
                } else {
                    0
                }
                val aboveY = squircleY - gapPx - barHeightPx
                val belowY = squircleY + squircleSizePx + gapPx
                val fallbackY = when {
                    aboveY >= 0 -> aboveY
                    belowY + barHeightPx <= screenHeightPx -> belowY
                    squircleY >= screenHeightPx - (squircleY + squircleSizePx) -> aboveY.coerceIn(0, maxBarY)
                    else -> belowY.coerceIn(0, maxBarY)
                }
                IntOffsetPx(x = fallbackX, y = fallbackY)
            }
        }
    }
}
