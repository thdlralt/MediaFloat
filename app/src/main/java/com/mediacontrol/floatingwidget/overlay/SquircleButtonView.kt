// Added by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import sw2.io.mediafloat.model.WidgetOverlayColors
import kotlin.math.min
import androidx.compose.ui.graphics.Path as ComposePath

class SquircleShape(
    private val exponent: Float = SquircleGeometry.DEFAULT_EXPONENT
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val points = SquircleGeometry.sampleSuperellipsePoints(
            width = size.width,
            height = size.height,
            exponent = exponent
        )
        val path = ComposePath().apply {
            if (points.isNotEmpty()) {
                moveTo(points.first().x, points.first().y)
                for (index in 1 until points.size) {
                    lineTo(points[index].x, points[index].y)
                }
                close()
            }
        }
        return Outline.Generic(path)
    }
}

internal class SquircleButtonView(
    context: Context,
    private val dpToPx: (Int) -> Int
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(1).coerceAtLeast(2).toFloat()
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val fillPath = Path()
    private val strokePath = Path()
    private val iconPath = Path()
    private val iconTempRect = RectF()
    private var isBarOpen = false

    init {
        isClickable = true
        isFocusable = false
    }

    fun applyAppearance(
        colors: WidgetOverlayColors,
        opacity: Float,
        barOpen: Boolean
    ) {
        isBarOpen = barOpen
        alpha = opacity.coerceIn(0.35f, 1f)
        fillPaint.color = colors.surfaceColor
        strokePaint.color = if (barOpen) colors.titleTextColor else colors.surfaceStrokeColor
        strokePaint.alpha = if (barOpen) 170 else android.graphics.Color.alpha(colors.surfaceStrokeColor)
        iconPaint.color = colors.titleTextColor
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val sizePx = dpToPx(SquircleOverlayLayoutCalculator.SQUIRCLE_SIZE_DP)
        setMeasuredDimension(sizePx, sizePx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildPaths(w.toFloat(), h.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) {
            return
        }
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(strokePath, strokePaint)
        canvas.drawPath(iconPath, iconPaint)
    }

    private fun rebuildPaths(width: Float, height: Float) {
        buildSuperellipsePath(fillPath, width, height, inset = 0f)
        buildSuperellipsePath(strokePath, width, height, inset = strokePaint.strokeWidth / 2f)
        buildMusicNotePath(width, height)
    }

    private fun buildSuperellipsePath(
        target: Path,
        width: Float,
        height: Float,
        inset: Float
    ) {
        target.reset()
        val points = SquircleGeometry.sampleSuperellipsePoints(
            width = width,
            height = height,
            inset = inset
        )
        if (points.isEmpty()) {
            return
        }
        target.moveTo(points.first().x, points.first().y)
        for (index in 1 until points.size) {
            target.lineTo(points[index].x, points[index].y)
        }
        target.close()
    }

    private fun buildMusicNotePath(width: Float, height: Float) {
        iconPath.reset()
        val iconBoxSize = min(width, height) * 0.52f
        val left = (width - iconBoxSize) / 2f
        val top = (height - iconBoxSize) / 2f
        val unit = iconBoxSize / 24f

        // Notehead circle matching Material music_note geometry in a 24x24 viewport.
        iconPath.addCircle(
            left + 10f * unit,
            top + 17f * unit,
            4f * unit,
            Path.Direction.CW
        )
        // Vertical stem connecting into the right edge of the notehead.
        iconTempRect.set(
            left + 12f * unit,
            top + 3.5f * unit,
            left + 14.2f * unit,
            top + 17f * unit
        )
        iconPath.addRect(iconTempRect, Path.Direction.CW)
        // Top horizontal flag.
        iconTempRect.set(
            left + 12f * unit,
            top + 3f * unit,
            left + 18.2f * unit,
            top + 6.8f * unit
        )
        iconPath.addRoundRect(iconTempRect, 1.1f * unit, 1.1f * unit, Path.Direction.CW)
    }
}
