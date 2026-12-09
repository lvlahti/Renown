package io.nekohasekai.sagernet.renown.desktop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.format.Formatter
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.renown.stats.AggregatedTrafficBucket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stacked time-series bar chart rendering real persistent Room `traffic_samples` buckets
 * (Proxy bytes in blue + Direct bytes in green), cleanly distinct from cumulative profile totals.
 */
class TimeSeriesChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var buckets: List<AggregatedTrafficBucket> = emptyList()
    private var timePattern: String = "HH:mm"

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    private val proxyBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val directBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun submit(items: List<AggregatedTrafficBucket>, dateLabelPattern: String) {
        buckets = items
        timePattern = dateLabelPattern
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val padLeft = 8f * density
        val padRight = 8f * density
        val padTop = 18f * density
        val padBottom = 18f * density
        val w = (width - padLeft - padRight).coerceAtLeast(1f)
        val h = (height - padTop - padBottom).coerceAtLeast(1f)

        val borderColor = context.getColorAttr(R.attr.throneBorder)
        val mutedColor = context.getColorAttr(R.attr.throneTextMuted)
        val proxyColor = ContextCompat.getColor(context, R.color.throne_chart_proxy)
        val directColor = ContextCompat.getColor(context, R.color.throne_chart_direct)

        gridPaint.color = borderColor
        gridPaint.alpha = 110
        for (i in 0..2) {
            val y = padTop + h * (i / 2f)
            canvas.drawLine(padLeft, y, padLeft + w, y, gridPaint)
        }

        val peak = buckets.maxOfOrNull { it.totalBytes } ?: 0L
        textPaint.textSize = 10f * density
        textPaint.color = mutedColor
        val peakLabel = if (peak > 0L) Formatter.formatShortFileSize(context, peak) else "0 B"
        canvas.drawText("Peak: $peakLabel", padLeft + 2f * density, padTop - 4f * density, textPaint)
        textPaint.color = proxyColor
        canvas.drawText("■ Proxy", padLeft + w - 108f * density, padTop - 4f * density, textPaint)
        textPaint.color = directColor
        canvas.drawText("■ Direct", padLeft + w - 52f * density, padTop - 4f * density, textPaint)

        if (buckets.isEmpty() || peak <= 0L) {
            textPaint.color = mutedColor
            canvas.drawText(
                "No time-series buckets recorded in this window yet.",
                padLeft + 6f * density,
                padTop + h / 2f,
                textPaint,
            )
            return
        }

        proxyBarPaint.color = proxyColor
        directBarPaint.color = directColor

        val count = buckets.size
        val slotWidth = w / count.toFloat()
        val gap = (slotWidth * 0.18f).coerceIn(1f * density, 4f * density)
        val barWidth = (slotWidth - gap).coerceAtLeast(2f * density)

        buckets.forEachIndexed { idx, bucket ->
            val left = padLeft + idx * slotWidth + gap / 2f
            val right = left + barWidth
            val totalRatio = (bucket.totalBytes.toFloat() / peak.toFloat()).coerceIn(0f, 1f)
            val totalHeight = h * totalRatio
            if (totalHeight <= 0.5f) return@forEachIndexed

            val proxyRatio = if (bucket.totalBytes > 0L) {
                bucket.totalProxy.toFloat() / bucket.totalBytes.toFloat()
            } else 0f
            val proxyHeight = totalHeight * proxyRatio
            val directHeight = totalHeight - proxyHeight

            val bottom = padTop + h
            if (proxyHeight > 0.5f) {
                canvas.drawRect(left, bottom - proxyHeight, right, bottom, proxyBarPaint)
            }
            if (directHeight > 0.5f) {
                canvas.drawRect(left, bottom - totalHeight, right, bottom - proxyHeight, directBarPaint)
            }
        }

        // Start, middle, end timestamps along bottom axis
        val fmt = SimpleDateFormat(timePattern, Locale.getDefault())
        textPaint.color = mutedColor
        val axisY = padTop + h + 13f * density
        val firstLabel = fmt.format(Date(buckets.first().bucketStartMs))
        val midLabel = fmt.format(Date(buckets[buckets.size / 2].bucketStartMs))
        val lastLabel = fmt.format(Date(buckets.last().bucketStartMs))
        canvas.drawText(firstLabel, padLeft, axisY, textPaint)
        canvas.drawText(midLabel, padLeft + w / 2f - textPaint.measureText(midLabel) / 2f, axisY, textPaint)
        canvas.drawText(lastLabel, padLeft + w - textPaint.measureText(lastLabel), axisY, textPaint)
    }
}
