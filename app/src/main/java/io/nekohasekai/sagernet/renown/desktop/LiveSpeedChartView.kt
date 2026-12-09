package io.nekohasekai.sagernet.renown.desktop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.format.Formatter
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.getColorAttr

/**
 * Compact desktop-style live throughput line chart for the integrated monitoring panel.
 * Plots real-time Proxy (#2A78D6) and Direct (#1BAF7A) speed series with crisp gridlines.
 */
class LiveSpeedChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    data class Point(val proxyBps: Long, val directBps: Long)

    private var samples: List<Point> = emptyList()

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    private val proxyLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val proxyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val directLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val fillPath = Path()

    fun submit(points: List<Point>) {
        samples = points
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val padLeft = 8f * density
        val padRight = 8f * density
        val padTop = 16f * density
        val padBottom = 16f * density
        val w = (width - padLeft - padRight).coerceAtLeast(1f)
        val h = (height - padTop - padBottom).coerceAtLeast(1f)

        val borderColor = context.getColorAttr(R.attr.throneBorder)
        val mutedColor = context.getColorAttr(R.attr.throneTextMuted)
        val proxyColor = ContextCompat.getColor(context, R.color.throne_chart_proxy)
        val directColor = ContextCompat.getColor(context, R.color.throne_chart_direct)

        gridPaint.color = borderColor
        gridPaint.alpha = 110
        for (i in 0..3) {
            val y = padTop + h * (i / 3f)
            canvas.drawLine(padLeft, y, padLeft + w, y, gridPaint)
        }

        val maxVal = samples.maxOfOrNull { maxOf(it.proxyBps, it.directBps) }?.coerceAtLeast(1024L) ?: 1024L

        labelPaint.color = mutedColor
        labelPaint.textSize = 10f * density
        val peakText = "${Formatter.formatShortFileSize(context, maxVal)}/s"
        canvas.drawText(peakText, padLeft + 2f * density, padTop - 4f * density, labelPaint)

        // Legend top-right
        val legendY = padTop - 4f * density
        labelPaint.color = proxyColor
        canvas.drawText("■ Proxy", padLeft + w - 108f * density, legendY, labelPaint)
        labelPaint.color = directColor
        canvas.drawText("■ Direct", padLeft + w - 52f * density, legendY, labelPaint)

        if (samples.size < 2) {
            labelPaint.color = mutedColor
            canvas.drawText("Waiting for live throughput samples…", padLeft + 8f * density, padTop + h / 2f, labelPaint)
            return
        }

        proxyLinePaint.color = proxyColor
        proxyLinePaint.strokeWidth = 2f * density
        proxyFillPaint.color = proxyColor
        proxyFillPaint.alpha = 42
        drawSeries(canvas, padLeft, padTop, w, h, maxVal, proxyLinePaint, proxyFillPaint) { it.proxyBps }

        directLinePaint.color = directColor
        directLinePaint.strokeWidth = 1.8f * density
        drawSeries(canvas, padLeft, padTop, w, h, maxVal, directLinePaint, null) { it.directBps }
    }

    private inline fun drawSeries(
        canvas: Canvas,
        left: Float,
        top: Float,
        w: Float,
        h: Float,
        maxVal: Long,
        linePaint: Paint,
        fillPaint: Paint?,
        selector: (Point) -> Long,
    ) {
        path.reset()
        fillPath.reset()
        val lastIdx = (samples.size - 1).coerceAtLeast(1)
        samples.forEachIndexed { idx, pt ->
            val x = left + w * (idx.toFloat() / lastIdx)
            val ratio = (selector(pt).toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val y = top + h * (1f - ratio)
            if (idx == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, top + h)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        if (fillPaint != null) {
            fillPath.lineTo(left + w, top + h)
            fillPath.close()
            canvas.drawPath(fillPath, fillPaint)
        }
        canvas.drawPath(path, linePaint)
    }
}
